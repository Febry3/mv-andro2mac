package dev.febry.tray.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoveryProtocolTest {
    private val macId = Hex.decode("26e5ab12cd34ef567890aabbccddeeff")
    private val macIdB64 = Base64Url.encode(macId)

    @Test
    fun parsesValidResponse() {
        val raw = "TRAY-HERE 1 54346 $macIdB64".toByteArray(Charsets.UTF_8)
        val beacon = DiscoveryProtocol.parseResponse(raw)
        assertNotNull(beacon)
        assertEquals(54346, beacon!!.port)
        assertArrayEquals(macId, beacon.macId)
    }

    @Test
    fun derivesServiceNameLikeMac() {
        assertEquals("Tray-26e5", DiscoveryProtocol.serviceName(macId))
    }

    @Test
    fun rejectsMalformedResponses() {
        assertNull(DiscoveryProtocol.parseResponse(ByteArray(0)))
        assertNull(DiscoveryProtocol.parseResponse("nope".toByteArray()))
        assertNull(DiscoveryProtocol.parseResponse("TRAY-HERE 2 54346 $macIdB64".toByteArray()))
        assertNull(DiscoveryProtocol.parseResponse("TRAY-HERE 1 0 $macIdB64".toByteArray()))
        assertNull(DiscoveryProtocol.parseResponse("TRAY-HERE 1 99999 $macIdB64".toByteArray()))
        assertNull(DiscoveryProtocol.parseResponse("TRAY-HERE 1 54346 not_base64!!".toByteArray()))
        assertNull(DiscoveryProtocol.parseResponse("TRAY-HERE 1 54346 AA".toByteArray()))
        assertNull(DiscoveryProtocol.parseResponse(ByteArray(200) { 0x41 }))
        assertNull(DiscoveryProtocol.parseResponse(byteArrayOf(0x01, 0x02, 0x03), length = 2))
    }
}
