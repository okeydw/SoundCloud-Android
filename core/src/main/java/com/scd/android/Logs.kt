package com.scd.android

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

object Logs {
    private const val MAX = 2000
    private val lock = Any()
    private val buffer = ArrayDeque<String>(MAX + 1)
    private val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val dateObj = Date()
    private val publishPending = AtomicBoolean(false)
    @Volatile
    private var count = 0

    private var version by mutableIntStateOf(0)
    val lines: List<String> by derivedStateOf {
        version
        synchronized(lock) { buffer.toList() }
    }
    var totalCount by mutableIntStateOf(0)
        private set

    fun add(tag: String, msg: String) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            dateObj.time = now
            val line = "[${dateFormat.format(dateObj)}] $tag · $msg"
            buffer.addFirst(line)
            while (buffer.size > MAX) buffer.removeLast()
            count++
        }
        if (publishPending.compareAndSet(false, true)) {
            postMain {
                publishPending.set(false)
                val total = synchronized(lock) { count }
                totalCount = total
                version++
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            count = 0
        }
        postMain {
            publishPending.set(false)
            totalCount = 0
            version++
        }
    }

    fun dump(): String = synchronized(lock) { buffer.joinToString("\n") }

    fun recent(limit: Int = 60): String = synchronized(lock) {
        buffer.take(limit).joinToString("\n")
    }
}
