package com.scd.android

import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

@Serializable
internal data class PresenceFile(val size: Long, val sha256: String)

@Serializable
internal data class PresencePackage(
    val offset: Long, val size: Long, val sha256: String, val files: Map<String, PresenceFile>,
)

@Serializable
internal data class PresenceCatalog(val size: Long, val sha256: String, val abis: Map<String, PresencePackage>)

internal class PresenceFiles(private val root: File, private val pack: PresencePackage) {
    val directory = File(root, pack.sha256)

    init {
        require(pack.sha256.matches(Regex("[a-f0-9]{64}")))
        require(pack.offset >= 0)
        require(pack.size in 1..48_000_000)
        require(pack.files.keys == setOf("presence.jar", "libdiscord_partner_sdk.so", "libscd_presence.so", "NOTICE.txt"))
        require(pack.files.values.all { it.size in 1..48_000_000 && it.sha256.matches(Regex("[a-f0-9]{64}")) })
    }

    fun ready(checkActive: () -> Unit = {}): Boolean = directory.isDirectory && pack.files.all { (name, spec) ->
        checkActive()
        val file = File(directory, name)
        file.isFile && file.length() == spec.size && file.inputStream().use { digest(it, checkActive) == spec.sha256 }
    }

    fun prune() {
        root.listFiles()?.filter { it != directory &&
            (it.name.startsWith("transfer-") || it.name.startsWith("install-") || it.name.matches(Regex("[a-f0-9]{64}")))
        }?.forEach { it.deleteRecursively() }
    }

    fun install(input: InputStream, progress: (Long) -> Unit, verifying: () -> Unit) {
        Files.createDirectories(root.toPath())
        val archive = File.createTempFile("transfer-", ".zip", root)
        val staging = Files.createTempDirectory(root.toPath(), "install-").toFile()
        try {
            val hash = FileOutputStream(archive).use { checkedCopy(input, it, pack.size, progress) }
            if (hash != pack.sha256) throw IOException("Module checksum mismatch")
            verifying()
            ZipFile(archive).use { zip ->
                if (zip.size() != pack.files.size) throw IOException("Unexpected module contents")
                for ((name, spec) in pack.files) {
                    val entry = zip.getEntry(name) ?: throw IOException("Incomplete module")
                    if (entry.size != spec.size) throw IOException("Invalid component size")
                    val dest = File(staging, name)
                    FileOutputStream(dest).use { output ->
                        if (!dest.setReadOnly()) throw IOException("Could not protect component")
                        zip.getInputStream(entry).use { source ->
                            if (checkedCopy(source, output, spec.size) != spec.sha256) throw IOException("Invalid component digest")
                        }
                        output.fd.sync()
                    }
                }
            }
            if (directory.exists()) {
                if (ready()) return
                if (!directory.deleteRecursively()) throw IOException("Could not replace damaged module")
            }
            Files.move(staging.toPath(), directory.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            archive.delete()
            staging.deleteRecursively()
        }
    }

    private fun digest(input: InputStream, checkActive: () -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        while (true) {
            checkActive()
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHex()
    }

    private fun checkedCopy(input: InputStream, output: FileOutputStream, expected: Long, progress: (Long) -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        var written = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            written += read
            if (written > expected) throw IOException("Module exceeds expected size")
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            progress(written)
        }
        if (written != expected) throw IOException("Incomplete module transfer")
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
