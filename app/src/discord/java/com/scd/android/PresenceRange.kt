package com.scd.android

import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

internal class PresenceRange(private val offset: Long, private val size: Long, private val total: Long) {
    init {
        require(total in 1..192_000_000 && size in 1..total && offset in 0..total - size)
    }

    private val bounds = "$offset-${offset + size - 1}"
    val header = "bytes=$bounds"

    fun install(status: Int, contentRange: String?, length: Long, input: InputStream, files: PresenceFiles,
                progress: (Int) -> Unit, verifying: () -> Unit) {
        when (status) {
            206 -> {
                if (contentRange != "bytes $bounds/$total" || (length >= 0 && length != size))
                    throw IOException("Unexpected module byte range")
                files.install(input, { progress((it * 100 / size).toInt()) }, verifying)
            }
            200 -> {
                if (length >= 0 && length != total) throw IOException("Unexpected bundle size")
                val end = offset + size
                val buffer = ByteArray(32 * 1024)
                var skipped = 0L
                while (skipped < offset) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), offset - skipped).toInt())
                    if (count < 0) throw EOFException("Incomplete module bundle")
                    skipped += count
                    progress((skipped * 100 / end).toInt())
                }
                files.install(PartInput(input, size), { progress(((offset + it) * 100 / end).toInt()) }, verifying)
            }
            else -> throw IOException("HTTP $status")
        }
    }

    private class PartInput(source: InputStream, private var left: Long) : FilterInputStream(source) {
        override fun read(bytes: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (left == 0L) return -1
            val count = super.read(bytes, off, minOf(left, len.toLong()).toInt())
            if (count > 0) left -= count
            return count
        }

        override fun read(): Int {
            if (left == 0L) return -1
            return super.read().also { if (it >= 0) left-- }
        }
    }
}
