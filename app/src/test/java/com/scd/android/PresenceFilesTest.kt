package com.scd.android

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

class PresenceFilesTest {
    @get:Rule val temp = TemporaryFolder()
    private val root = listOf(File("."), File("..")).first { it.resolve("distribution/SoundCloud-Discord.zip").isFile }
    private val bundle = root.resolve("distribution/SoundCloud-Discord.zip")
    private val catalog = Json.decodeFromString<PresenceCatalog>(root.resolve("app/src/main/assets/discord-presence.json").readText())

    @Test fun releaseBundleInstallsThePinnedPartForEveryArchitecture() {
        assertEquals(catalog.size, bundle.length())
        val bytes = bundle.readBytes()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(catalog.sha256, digest)
        assertEquals(setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"), catalog.abis.keys)
        ZipFile(bundle).use { zip ->
            assertEquals(catalog.abis.keys.map { "$it.zip" }.toSet(), zip.entries().asSequence().map { it.name }.toSet())
        }
        for ((abi, part) in catalog.abis) {
            val files = PresenceFiles(temp.newFolder(abi), part)
            val range = PresenceRange(part.offset, part.size, catalog.size)
            val contentRange = "bytes ${range.header.removePrefix("bytes=")}/${catalog.size}"
            val slice = bytes.inputStream(part.offset.toInt(), part.size.toInt())
            var progress = -1
            var checked = false
            range.install(206, contentRange, part.size, slice, files, {
                assertTrue(it in progress..100)
                progress = it
            }, { checked = true })
            assertTrue(checked)
            assertEquals(100, progress)
            assertTrue(PresenceFiles(files.directory.parentFile!!, part).ready())
            assertTrue(files.directory.listFiles()!!.all { it.setWritable(true) })
        }
    }

    @Test fun fullHttpResponseInstallsOnlyTheRequestedArchitecture() {
        val part = catalog.abis.getValue("x86")
        val files = PresenceFiles(temp.root, part)
        val input = bundle.readBytes().inputStream()
        var progress = 0
        PresenceRange(part.offset, part.size, catalog.size).install(200, null, catalog.size, input, files, { progress = it }, {})
        assertEquals(100, progress)
        assertEquals(catalog.size - part.offset - part.size, input.available().toLong())
        assertTrue(files.ready())
        assertTrue(files.directory.listFiles()!!.all { it.setWritable(true) })
    }

    @Test fun rejectsWrongRangesAndDamagedDownloadsAndAllowsRetry() {
        val part = catalog.abis.getValue("arm64-v8a")
        val range = PresenceRange(part.offset, part.size, catalog.size)
        val files = PresenceFiles(temp.root, part)
        val valid = bundle.readBytes().copyOfRange(part.offset.toInt(), (part.offset + part.size).toInt())
        val contentRange = "bytes ${range.header.removePrefix("bytes=")}/${catalog.size}"
        assertThrows(IOException::class.java) { range.install(206, "bytes 0-1/2", part.size, valid.inputStream(), files, {}, {}) }
        assertThrows(IOException::class.java) { range.install(404, null, 0, valid.inputStream(), files, {}, {}) }
        assertThrows(IOException::class.java) { files.install(valid.inputStream(0, valid.size - 1), {}, {}) }
        valid[0] = valid[0].inc()
        assertThrows(IOException::class.java) { range.install(206, contentRange, part.size, valid.inputStream(), files, {}, {}) }
        assertFalse(files.ready())
        assertTrue(temp.root.listFiles()!!.isEmpty())
        valid[0] = valid[0].dec()
        range.install(206, contentRange, part.size, valid.inputStream(), files, {}, {})
        assertTrue(files.ready())
        assertTrue(files.directory.listFiles()!!.all { it.setWritable(true) })
        files.directory.resolve("presence.jar").writeText("broken")
        assertFalse(files.ready())
    }
}
