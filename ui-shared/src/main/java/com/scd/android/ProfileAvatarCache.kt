package com.scd.android

import okio.FileSystem
import okio.Path
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

internal class ProfileAvatarCache(root: Path, account: String) {
    private val fs = FileSystem.SYSTEM
    private val dir = root / "profile-avatars" / account.encodeUtf8().sha256().hex()
    private val index = dir / "current"

    data class Entry(val path: Path, val source: String, val checked: Long) {
        fun fresh(url: String, now: Long) =
            source == url.encodeUtf8().sha256().hex() && now - checked in 0 until 86_400_000L
    }

    fun read(): Entry? {
        if (!fs.exists(index)) return null
        val parts = fs.read(index) { readUtf8() }.lines()
        if (parts.size != 3 || !parts[0].matches(Regex("[0-9a-f]{64}"))) return null
        val path = dir / parts[0]
        return if (fs.exists(path)) Entry(path, parts[1], parts[2].toLongOrNull() ?: 0L) else null
    }

    fun save(url: String, bytes: ByteArray, now: Long): Entry {
        require(bytes.isNotEmpty())
        val digest = bytes.toByteString().sha256().hex()
        val path = dir / digest
        val entry = Entry(path, url.encodeUtf8().sha256().hex(), now)
        fs.createDirectories(dir)
        if (!fs.exists(path)) {
            val tmp = dir / "image.tmp"
            fs.write(tmp) { write(bytes) }
            fs.atomicMove(tmp, path)
        }
        val tmp = dir / "current.tmp"
        fs.write(tmp) { writeUtf8(listOf(digest, entry.source, now.toString()).joinToString("\n")) }
        fs.atomicMove(tmp, index)
        fs.list(dir).filter { it != index && it != path }.forEach { fs.delete(it) }
        return entry
    }
}
