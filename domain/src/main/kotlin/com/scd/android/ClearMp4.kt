package com.scd.android

import java.io.File
import java.io.RandomAccessFile

object ClearMp4 {
    private const val MAX_METADATA = 2 * 1024 * 1024

    fun needsRepair(prefix: ByteArray): Boolean {
        val moov = Cenc.findBox(prefix, listOf("moov")) ?: return false
        val box = prefix.copyOfRange(moov.first, moov.second)
        val moof = Cenc.findBox(prefix, listOf("moof")) ?: return false
        return encryptionOffsets(prefix.copyOfRange(moof.first, moof.second), clearTracks(box)).isNotEmpty()
    }

    fun clearTracksFromInit(init: ByteArray): Set<Int> {
        val moov = Cenc.findBox(init, listOf("moov")) ?: return emptySet()
        return clearTracks(init.copyOfRange(moov.first, moov.second))
    }

    fun repairSegment(segment: ByteArray, tracks: Set<Int>): ByteArray {
        if (tracks.isEmpty() || segment.size < 8) return segment
        var patched: ByteArray? = null
        Cenc.iterBoxes(segment, 0, segment.size) { type, start, end ->
            if (type == "moof") {
                val offsets = encryptionOffsets(segment.copyOfRange(start, end), tracks)
                if (offsets.isNotEmpty()) {
                    val out = patched ?: segment.copyOf().also { patched = it }
                    for (at in offsets) {
                        val pos = start + at
                        if (pos >= 0 && pos + 4 <= out.size) {
                            out[pos] = 0x66
                            out[pos + 1] = 0x72
                            out[pos + 2] = 0x65
                            out[pos + 3] = 0x65
                        }
                    }
                }
            }
        }
        return patched ?: segment
    }

    private fun encryptionOffsets(box: ByteArray, tracks: Set<Int>): List<Int> = buildList {
        if (tracks.isEmpty()) return@buildList
        Cenc.iterBoxes(box, 8, box.size) { child, start, end ->
            if (child == "traf") {
                var trackId: Int? = null
                Cenc.iterBoxes(box, start + 8, end) { field, at, _ ->
                    if (field == "tfhd") trackId = id(box, at + 12)
                }
                if (trackId in tracks) Cenc.iterBoxes(box, start + 8, end) { field, at, _ ->
                    if (field == "senc" || field == "saiz" || field == "saio") add(at + 4)
                }
            }
        }
    }

    private fun id(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset > bytes.size - 4) return null
        return (0..3).fold(0) { value, i -> (value shl 8) or (bytes[offset + i].toInt() and 255) }
    }

    private fun u32(bytes: ByteArray, offset: Int): Long? {
        if (offset < 0 || offset > bytes.size - 4) return null
        return ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
    }

    private fun u64(bytes: ByteArray, offset: Int): Long? {
        if (offset < 0 || offset > bytes.size - 8) return null
        var v = 0L
        for (i in 0..7) v = (v shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        return v
    }

    fun declaredDurationMs(prefix: ByteArray): Long? {
        if (prefix.size < 16) return null
        if (prefix[4] != 0x66.toByte() || prefix[5] != 0x74.toByte() || prefix[6] != 0x79.toByte() || prefix[7] != 0x70.toByte()) {
            return null
        }
        var o = 0
        while (o <= prefix.size - 8) {
            val rawSize = u32(prefix, o) ?: return null
            val type = String(prefix, o + 4, 4, Charsets.US_ASCII)
            var hdr = 8
            val boxSize = when {
                rawSize == 1L -> {
                    hdr = 16
                    u64(prefix, o + 8) ?: return null
                }
                rawSize == 0L -> (prefix.size - o).toLong()
                else -> rawSize
            }
            if (boxSize < hdr) return null
            if (type == "moov") {
                val limit = if (boxSize > Int.MAX_VALUE.toLong() || o.toLong() + boxSize > prefix.size.toLong()) {
                    prefix.size
                } else {
                    o + boxSize.toInt()
                }
                return mvhdDurationMs(prefix, o + hdr, limit)
            }
            val next = o.toLong() + boxSize
            if (next <= o.toLong() || next > prefix.size.toLong()) return null
            o = next.toInt()
        }
        return null
    }

    private fun mvhdDurationMs(bytes: ByteArray, start: Int, end: Int): Long? {
        var o = start
        while (o <= end - 8) {
            val rawSize = u32(bytes, o) ?: return null
            val type = String(bytes, o + 4, 4, Charsets.US_ASCII)
            var hdr = 8
            val boxSize = when {
                rawSize == 1L -> {
                    hdr = 16
                    u64(bytes, o + 8) ?: return null
                }
                rawSize == 0L -> (end - o).toLong()
                else -> rawSize
            }
            if (boxSize < hdr) return null
            val boxEnd = if (boxSize > Int.MAX_VALUE.toLong() || o.toLong() + boxSize > end.toLong()) {
                end
            } else {
                o + boxSize.toInt()
            }
            if (type == "mvhd") {
                val body = o + hdr
                if (body >= boxEnd) return null
                val version = bytes[body].toInt() and 0xFF
                return when (version) {
                    0 -> {
                        if (body + 20 > boxEnd) return null
                        val timescale = u32(bytes, body + 12) ?: return null
                        val duration = u32(bytes, body + 16) ?: return null
                        if (timescale <= 0L || duration <= 0L || duration == 0xFFFFFFFFL) return null
                        (duration * 1000L) / timescale
                    }
                    1 -> {
                        if (body + 32 > boxEnd) return null
                        val timescale = u32(bytes, body + 20) ?: return null
                        val duration = u64(bytes, body + 24) ?: return null
                        if (timescale <= 0L || duration <= 0L) return null
                        (duration * 1000L) / timescale
                    }
                    else -> null
                }
            }
            val next = o.toLong() + boxSize
            if (next <= o.toLong() || next > end.toLong()) return null
            o = next.toInt()
        }
        return null
    }

    private fun clearTracks(moov: ByteArray): Set<Int> = buildSet {
        Cenc.iterBoxes(moov, 8, moov.size) { type, start, end ->
            if (type == "trak") {
                val track = moov.copyOfRange(start, end)
                val header = Cenc.findBox(track, listOf("trak", "tkhd"))
                val entries = Cenc.findBox(track, listOf("trak", "mdia", "minf", "stbl", "stsd"))
                if (header != null && entries != null && header.first + 9 <= header.second) {
                    var clear = false
                    var encrypted = false
                    Cenc.iterBoxes(track, entries.first + 16, entries.second) { entry, _, _ ->
                        if (entry == "mp4a") clear = true
                        if (entry == "enca" || entry == "encv") encrypted = true
                    }
                    val offset = header.first + if (track[header.first + 8].toInt() == 1) 28 else 20
                    if (clear && !encrypted) id(track, offset)?.let { add(it) }
                }
            }
        }
    }

    fun repair(file: File) {
        RandomAccessFile(file, "rw").use { data ->
            if (data.length() < 8) return
            data.seek(4)
            if (data.readInt() != 0x66747970) return
            var tracks = emptySet<Int>()
            var offset = 0L
            while (offset <= data.length() - 8) {
                data.seek(offset)
                var size = data.readInt().toLong() and 0xffffffffL
                val type = data.readInt()
                var headerSize = 8
                if (size == 1L) {
                    if (offset > data.length() - 16) return
                    size = data.readLong()
                    headerSize = 16
                } else if (size == 0L) size = data.length() - offset
                if (size < headerSize || size > data.length() - offset) return
                if (headerSize == 8 && size <= MAX_METADATA && (type == 0x6d6f6f76 || type == 0x6d6f6f66)) {
                    val box = ByteArray(size.toInt())
                    data.seek(offset)
                    data.readFully(box)
                    if (type == 0x6d6f6f76) tracks = clearTracks(box)
                    else for (at in encryptionOffsets(box, tracks)) {
                        data.seek(offset + at)
                        data.writeInt(0x66726565)
                    }
                }
                offset += size
            }
        }
    }
}
