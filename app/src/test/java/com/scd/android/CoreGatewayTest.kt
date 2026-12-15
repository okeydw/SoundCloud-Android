package com.scd.android

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class CoreGatewayTest {
    private class Backend : CoreBackend {
        var next = 0L
        val pending = mutableMapOf<Long, (String) -> Unit>()
        val inputs = mutableMapOf<Long, JsonObject>()
        val cancelled = mutableSetOf<Long>()
        var cacheResponse = "{\"value\":null}"
        override fun prepare() = ++next
        override fun execute(input: String, complete: (String) -> Unit) {
            val request = Json.parseToJsonElement(input).jsonObject
            val id = request.getValue("id").jsonPrimitive.long
            inputs[id] = request
            pending[id] = complete
        }
        override fun cancel(id: Long) { cancelled.add(id) }
        override fun cache(input: String) = cacheResponse
    }

    @After fun reset() { CoreGateway.backend = null }

    @Test fun cancellingOneReadDoesNotCancelAnotherOrDeliverItsLateReply() = runBlocking {
        val native = Backend().also { CoreGateway.backend = it }
        var firstDelivered = false
        var secondStatus = 0
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            CoreGateway.get("/me", "old-session", false, listOf("r1"))
            firstDelivered = true
        }
        val second = launch(start = CoroutineStart.UNDISPATCHED) {
            secondStatus = CoreGateway.get("/me", "new-session", true, listOf("r2"))!!.status
        }
        first.cancel()
        first.join()
        assertTrue(1L in native.cancelled)
        assertFalse(2L in native.cancelled)
        native.pending.getValue(1)("{\"status\":200}")
        native.pending.getValue(2)("{\"status\":200}")
        second.join()
        assertFalse(firstDelivered)
        assertEquals(200, secondStatus)
        assertEquals("old-session", native.inputs.getValue(1).getValue("session").jsonPrimitive.content)
        assertEquals("new-session", native.inputs.getValue(2).getValue("session").jsonPrimitive.content)
    }

    @Test fun absentNativeLibraryKeepsLegacyTransportAvailable() = runBlocking {
        assertNull(CoreGateway.get("/me", "account", false, listOf("r1")))
    }

    @Test fun unavailableCoreCacheDoesNotReturnAnEmptyLibrarySnapshot() {
        val native = Backend().also { CoreGateway.backend = it }
        native.cacheResponse = "{\"error\":\"disk full\"}"
        assertNull(CoreGateway.page("read", "library_LIKES_0", "account"))
        native.cacheResponse = "{broken"
        assertNull(CoreGateway.page("read", "library_LIKES_0", "account"))
        native.cacheResponse = "{\"value\":{\"tracks\":[],\"more\":false}}"
        assertNotNull(CoreGateway.page("read", "library_LIKES_0", "account"))
    }
}
