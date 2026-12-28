package com.scd.android

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class PresenceFilesTest {
    @get:Rule val temp = TemporaryFolder()
    private val root = listOf(File("."), File("..")).first { it.resolve("app/src/main/assets/discord-presence.json").isFile }
    private val shippedCatalog = Json.decodeFromString<PresenceCatalog>(root.resolve("app/src/main/assets/discord-presence.json").readText())
    private val expectedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    private val expectedFiles = listOf("presence.jar", "libdiscord_partner_sdk.so", "libscd_presence.so", "NOTICE.txt")

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun buildFixture(): Pair<ByteArray, PresenceCatalog> {
        val outerBaos = ByteArrayOutputStream()
        val abis = linkedMapOf<String, PresencePackage>()
        ZipOutputStream(outerBaos).use { outerZip ->
            for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")) {
                val innerBaos = ByteArrayOutputStream()
                val fileSpecs = linkedMapOf<String, PresenceFile>()
                ZipOutputStream(innerBaos).use { innerZip ->
                    for (name in expectedFiles) {
                        val content = "$abi:$name:fixture".repeat(8).toByteArray(Charsets.UTF_8)
                        innerZip.putNextEntry(ZipEntry(name))
                        innerZip.write(content)
                        innerZip.closeEntry()
                        fileSpecs[name] = PresenceFile(content.size.toLong(), sha256(content))
                    }
                }
                val partBytes = innerBaos.toByteArray()
                val crc = CRC32().apply { update(partBytes) }.value
                val entry = ZipEntry("$abi.zip").apply {
                    method = ZipEntry.STORED
                    size = partBytes.size.toLong()
                    compressedSize = partBytes.size.toLong()
                    this.crc = crc
                }
                outerZip.putNextEntry(entry)
                outerZip.flush()
                val offset = outerBaos.size().toLong()
                outerZip.write(partBytes)
                outerZip.flush()
                outerZip.closeEntry()
                abis[abi] = PresencePackage(offset, partBytes.size.toLong(), sha256(partBytes), fileSpecs)
            }
        }
        val outerBytes = outerBaos.toByteArray()
        return outerBytes to PresenceCatalog(outerBytes.size.toLong(), sha256(outerBytes), abis)
    }

    private fun verifyBundle(bundleFile: File, catalog: PresenceCatalog, folderPrefix: String) {
        assertEquals(catalog.size, bundleFile.length())
        val bytes = bundleFile.readBytes()
        assertEquals(catalog.sha256, sha256(bytes))
        assertEquals(expectedAbis, catalog.abis.keys)
        ZipFile(bundleFile).use { zip ->
            assertEquals(catalog.abis.keys.map { "$it.zip" }.toSet(), zip.entries().asSequence().map { it.name }.toSet())
        }
        for ((abi, part) in catalog.abis) {
            val files = PresenceFiles(temp.newFolder("$folderPrefix-$abi"), part)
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

    @Test fun releaseBundleInstallsThePinnedPartForEveryArchitecture() {
        assertEquals(expectedAbis, shippedCatalog.abis.keys)
        for ((abi, part) in shippedCatalog.abis) {
            PresenceFiles(temp.newFolder("shipped-$abi"), part)
            PresenceRange(part.offset, part.size, shippedCatalog.size)
        }
        val (fixtureBytes, fixtureCatalog) = buildFixture()
        val fixtureFile = temp.newFile("fixture.zip").apply { writeBytes(fixtureBytes) }
        verifyBundle(fixtureFile, fixtureCatalog, "fixture")
        val realBundle = root.resolve("distribution/SoundCloud-Discord.zip")
        if (realBundle.isFile) {
            verifyBundle(realBundle, shippedCatalog, "real")
        }
    }

    @Test fun fullHttpResponseInstallsOnlyTheRequestedArchitecture() {
        val (bytes, catalog) = buildFixture()
        val part = catalog.abis.getValue("x86")
        val files = PresenceFiles(temp.root, part)
        val input = bytes.inputStream()
        var progress = 0
        PresenceRange(part.offset, part.size, catalog.size).install(200, null, catalog.size, input, files, { progress = it }, {})
        assertEquals(100, progress)
        assertEquals(catalog.size - part.offset - part.size, input.available().toLong())
        assertTrue(files.ready())
        assertTrue(files.directory.listFiles()!!.all { it.setWritable(true) })
    }

    @Test fun rejectsWrongRangesAndDamagedDownloadsAndAllowsRetry() {
        val (bytes, catalog) = buildFixture()
        val part = catalog.abis.getValue("arm64-v8a")
        val range = PresenceRange(part.offset, part.size, catalog.size)
        val files = PresenceFiles(temp.root, part)
        val valid = bytes.copyOfRange(part.offset.toInt(), (part.offset + part.size).toInt())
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
