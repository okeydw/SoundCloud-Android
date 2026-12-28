package com.scd.android

import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileAvatarCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun offlineRestartAndAccountSwitch() {
        val root = folder.root.absolutePath.toPath()
        val remote = "https://example.org/avatar.jpg"
        val first = ProfileAvatarCache(root, "first")
        val bytes = byteArrayOf(1, 2, 3)
        first.save(remote, bytes, 1000)
        val restored = ProfileAvatarCache(root, "first").read()!!
        assertArrayEquals(bytes, FileSystem.SYSTEM.read(restored.path) { readByteArray() })
        assertTrue(restored.fresh(remote, 1001))
        assertFalse(restored.fresh(remote, 1000 + 86_400_000))
        assertFalse(restored.fresh("$remote?new", 1001))
        assertNull(ProfileAvatarCache(root, "second").read())
    }

    @Test fun replacementKeepsLastGoodImageUntilCommit() {
        val root = folder.root.absolutePath.toPath()
        val cache = ProfileAvatarCache(root, "user")
        val old = cache.save("url", byteArrayOf(1), 0)
        assertThrows(IllegalArgumentException::class.java) { cache.save("url", byteArrayOf(), 1) }
        assertEquals(old, cache.read())
        val new = cache.save("url", byteArrayOf(2), 2)
        assertEquals(new, cache.read())
        assertNotEquals(old.path, new.path)
        assertFalse(FileSystem.SYSTEM.exists(old.path))
    }
}
