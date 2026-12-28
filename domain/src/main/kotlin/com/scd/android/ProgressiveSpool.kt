package com.scd.android

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

class ProgressiveSpool(
    private val target: File,
    private val tmp: File,
    private val minReadyBytes: Long = 96L * 1024L,
    private val onFinalize: (File, File) -> Boolean,
) {
    private val lock = Object()
    private val out = tmp.outputStream().buffered(64 * 1024)
    @Volatile private var written = 0L
    @Volatile private var finished = false
    @Volatile private var error: IOException? = null
    @Volatile private var cancelled = false
    private var readers = 0
    private var waitingReaders = 0
    private var unflushed = 0
    private var readyFlushed = false
    private var writerThread: Thread? = null

    fun start(block: (ProgressiveSpool) -> Unit) {
        ProgressiveSpools.register(target, this)
        val thread = Thread({
            var ok = false
            try {
                block(this)
                runCatching { out.flush() }
                runCatching { out.close() }
                ok = synchronized(lock) {
                    if (unflushed > 0) {
                        written += unflushed
                        unflushed = 0
                        lock.notifyAll()
                    }
                    !cancelled
                }
                if (ok) {
                    runCatching { onFinalize(tmp, target) }
                }
            } catch (e: Throwable) {
                runCatching { out.close() }
                val io = (e as? IOException) ?: IOException(e.message ?: e.javaClass.simpleName, e)
                synchronized(lock) {
                    error = io
                }
            } finally {
                val shouldDelete = synchronized(lock) {
                    finished = true
                    lock.notifyAll()
                    readers == 0
                }
                ProgressiveSpools.remove(target, this)
                if (shouldDelete) runCatching { tmp.delete() }
            }
        }, "progressive-spool").apply { isDaemon = true }
        synchronized(lock) {
            writerThread = thread
        }
        thread.start()
    }

    fun append(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        if (length <= 0) return
        if (cancelled) throw InterruptedIOException("spool cancelled")
        out.write(data, offset, length)
        unflushed += length
        val needFlush = !readyFlushed || unflushed >= 32 * 1024 || synchronized(lock) { waitingReaders > 0 }
        if (needFlush) {
            out.flush()
            val flushed = unflushed
            unflushed = 0
            synchronized(lock) {
                if (cancelled) throw InterruptedIOException("spool cancelled")
                written += flushed
                if (written >= minReadyBytes) readyFlushed = true
                lock.notifyAll()
            }
        }
    }

    fun awaitReady(timeoutMs: Long = 30_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        synchronized(lock) {
            while (written < minReadyBytes && !finished && error == null && !cancelled) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0L) break
                try {
                    lock.wait(left)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("spool cancelled")
                }
            }
            if (cancelled) throw InterruptedIOException("spool cancelled")
            if (written == 0L && error != null) throw error!!
            if (written == 0L && finished) throw IOException("empty progressive spool")
            if (written == 0L) {
                cancelled = true
                writerThread?.interrupt()
                lock.notifyAll()
                ProgressiveSpools.remove(target, this)
                throw SocketTimeoutException("progressive spool timeout")
            }
        }
    }

    fun openReader(position: Long): Reader? {
        synchronized(lock) {
            if (cancelled || (finished && error != null && position >= written)) return null
            val raf = runCatching { RandomAccessFile(tmp, "r") }.getOrNull() ?: return null
            readers++
            return Reader(this, raf, position)
        }
    }

    fun cancelIfUnused() {
        val deleteNow = synchronized(lock) {
            if (readers > 0) return
            if (!finished) {
                cancelled = true
                writerThread?.interrupt()
                lock.notifyAll()
                false
            } else {
                true
            }
        }
        ProgressiveSpools.remove(target, this)
        if (deleteNow) runCatching { tmp.delete() }
    }

    class Reader(
        private val spool: ProgressiveSpool,
        private val raf: RandomAccessFile,
        private var pos: Long,
    ) : Closeable {
        private var closed = false
        private var rafPos = -1L

        fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (closed || length <= 0) return 0
            val available: Long
            synchronized(spool.lock) {
                while (pos >= spool.written && !spool.finished && spool.error == null && !spool.cancelled) {
                    spool.waitingReaders++
                    try {
                        spool.lock.wait(100L)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw InterruptedIOException("spool cancelled")
                    } finally {
                        spool.waitingReaders--
                    }
                }
                if (spool.cancelled) throw InterruptedIOException("spool cancelled")
                if (pos >= spool.written) {
                    spool.error?.let { throw it }
                    return -1
                }
                available = spool.written - pos
            }
            val count = minOf(length.toLong(), available).toInt()
            if (rafPos != pos) raf.seek(pos)
            val n = raf.read(buffer, offset, count)
            if (n > 0) {
                pos += n
                rafPos = pos
            }
            return n
        }

        override fun close() {
            if (closed) return
            closed = true
            runCatching { raf.close() }
            var deleteNow = false
            var cancelWriter = false
            synchronized(spool.lock) {
                if (spool.readers > 0) spool.readers--
                if (spool.readers == 0) {
                    if (!spool.finished) {
                        spool.cancelled = true
                        spool.writerThread?.interrupt()
                        spool.lock.notifyAll()
                        cancelWriter = true
                    } else {
                        deleteNow = true
                    }
                }
            }
            if (cancelWriter || deleteNow) ProgressiveSpools.remove(spool.target, spool)
            if (deleteNow) runCatching { spool.tmp.delete() }
        }
    }
}

fun spoolOutputStream(spool: ProgressiveSpool): OutputStream = object : OutputStream() {
    override fun write(b: Int) {
        spool.append(byteArrayOf(b.toByte()), 0, 1)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        spool.append(b, off, len)
    }
}

object ProgressiveSpools {
    private val active = ConcurrentHashMap<String, ProgressiveSpool>()

    fun get(target: File): ProgressiveSpool? = active[target.absolutePath]

    fun register(target: File, spool: ProgressiveSpool) {
        active[target.absolutePath] = spool
    }

    fun remove(target: File, spool: ProgressiveSpool) {
        active.remove(target.absolutePath, spool)
    }
}
