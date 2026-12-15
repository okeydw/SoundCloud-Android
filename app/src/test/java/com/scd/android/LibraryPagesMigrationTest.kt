package com.scd.android

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test

class LibraryPagesMigrationTest {
    private val values = mutableMapOf<String, String>()
    private val core = PageBackend()
    private val sessionField = Api::class.java.getDeclaredField("sessionId").apply { isAccessible = true }
    private var previousSession: String? = null
    private var previousStore: SharedPreferences? = null
    private var previousBackend: CoreBackend? = null
    private val name = "library_LIKES_0"

    private class PageBackend : CoreBackend {
        val pages = mutableMapOf<String, JsonElement>()
        var failWrites = false
        override fun prepare() = 0L
        override fun execute(input: String, complete: (String) -> Unit) = error("Unexpected network request")
        override fun cancel(id: Long) = Unit
        override fun cache(input: String): String {
            val command = Json.parseToJsonElement(input).jsonObject
            val operation = command.getValue("operation").jsonPrimitive.content
            val key = command["key"]?.jsonPrimitive?.content.orEmpty()
            if (operation == "write" && failWrites) return "{\"error\":\"disk full\"}"
            if (operation == "write") pages[key] = command.getValue("value")
            if (operation == "clear") pages.clear()
            return buildJsonObject { put("value", pages[key] ?: JsonNull) }.toString()
        }
    }

    @Before fun setup() {
        previousSession = Api.sessionId
        previousStore = LibraryPages.store
        previousBackend = CoreGateway.backend
        sessionField.set(null, "migration-session")
        val editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { proxy, method, args ->
            when (method.name) {
                "putString" -> { values[args[0] as String] = args[1] as String; proxy }
                "clear" -> { values.clear(); proxy }
                "apply" -> null
                else -> error(method.name)
            }
        }
        LibraryPages.store = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getString" -> values[args[0] as String] ?: args[1]
                "edit" -> editor
                else -> error(method.name)
            }
        } as SharedPreferences
        CoreGateway.backend = core
    }

    @After fun reset() {
        sessionField.set(null, previousSession)
        LibraryPages.store = previousStore
        CoreGateway.backend = previousBackend
    }

    private fun page(count: Int) = """{"tracks":[${(1..count).joinToString { """{"urn":"soundcloud:tracks:$it","title":"Track $it"}""" }}],"more":false}"""

    @Test fun upgradeRetainsAll150LikesAndUnsentChanges() = runBlocking {
        values[name] = page(150)
        values["changes"] = "pending choices from old version"
        core.pages[name] = Json.parseToJsonElement(page(5))
        val original = values.toMap()
        val read = LibraryPages.read(LibraryPages.ListKind.LIKES, 0)!!
        assertEquals(150, read.tracks.size)
        assertEquals("soundcloud:tracks:1", read.tracks.first().urn)
        assertEquals("soundcloud:tracks:150", read.tracks.last().urn)
        assertEquals(original, values)
        assertEquals(Json.parseToJsonElement(page(150)), core.pages[name])
    }

    @Test fun returningFromOldAppKeepsItsLatestChanges() = runBlocking {
        values[name] = page(6)
        core.pages[name] = Json.parseToJsonElement(page(150))
        assertEquals(6, LibraryPages.read(LibraryPages.ListKind.LIKES, 0)!!.tracks.size)
        assertEquals(Json.parseToJsonElement(page(6)), core.pages[name])
    }

    @Test fun coreWriteFailureStillLeavesTheLegacyPageReadable() = runBlocking {
        core.failWrites = true
        LibraryPages.save(LibraryPages.ListKind.LIKES, 0, listOf(Track(urn = "kept")), false, Api.sessionId)
        assertTrue(values.getValue(name).contains("kept"))
        assertEquals("kept", LibraryPages.read(LibraryPages.ListKind.LIKES, 0)!!.tracks.single().urn)
    }

    @Test fun damagedLegacyPageCanReadTheCoreBackup() = runBlocking {
        values[name] = "{truncated"
        core.pages[name] = Json.parseToJsonElement(page(150))
        assertEquals(150, LibraryPages.read(LibraryPages.ListKind.LIKES, 0)!!.tracks.size)
        assertEquals("{truncated", values[name])
    }

    @Test fun lateWriteFromPreviousAccountCannotReplaceCurrentLibrary() = runBlocking {
        values[name] = page(150)
        LibraryPages.save(LibraryPages.ListKind.LIKES, 0, emptyList(), false, "previous-session")
        assertEquals(page(150), values[name])
        assertTrue(core.pages.isEmpty())
    }
}
