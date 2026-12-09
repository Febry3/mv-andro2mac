package dev.febry.tray.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class PairingUriTest {
    private val macId = ByteArray(16) { (0x10 + it).toByte() }
    private val pairingId = ByteArray(16) { (0x40 + it).toByte() }
    private val key = ByteArray(32) { it.toByte() }

    private val mac = Base64Url.encode(macId)
    private val pid = Base64Url.encode(pairingId)
    private val k = Base64Url.encode(key)

    @Test
    fun `valid pairing URI parses all three binary values`() {
        val offer = PairingUri.parse("tray://pair?v=1&mac=$mac&pid=$pid&k=$k")
        assertArrayEquals(macId, offer.macId)
        assertArrayEquals(pairingId, offer.pairingId)
        assertArrayEquals(key, offer.key)
        assertEquals(16, offer.macId.size)
        assertEquals(16, offer.pairingId.size)
        assertEquals(32, offer.key.size)
    }

    @Test
    fun `encode then parse round-trips and is unpadded`() {
        val encoded = PairingUri.encode(PairingOffer(macId, pairingId, key))
        assertEquals("tray://pair?v=1&mac=$mac&pid=$pid&k=$k", encoded)
        assertFalse(mac.endsWith("="))
        assertFalse(pid.endsWith("="))
        assertFalse(k.endsWith("="))
        val parsed = PairingUri.parse(encoded)
        assertEquals(PairingOffer(macId, pairingId, key), parsed)
    }

    @Test
    fun `query key order is not significant`() {
        val offer = PairingUri.parse("tray://pair?k=$k&v=1&pid=$pid&mac=$mac")
        assertArrayEquals(macId, offer.macId)
    }

    @Test
    fun `malformed and hostile URIs are rejected`() {
        val bad = listOf(
            "",
            "tray://pair",
            "tray://pair?",
            "tray://pair?v=1&mac=$mac&pid=$pid",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=$k&x=1",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=$k&mac=$mac",
            "tray://pair?v=2&mac=$mac&pid=$pid&k=$k",
            "tray://pair?v=01&mac=$mac&pid=$pid&k=$k",
            "tray://pair?v=&mac=$mac&pid=$pid&k=$k",
            "tray://pair?v=1&mac=$mac=&pid=$pid&k=$k",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=$k#fragment",
            "tray://pair/x?v=1&mac=$mac&pid=$pid&k=$k",
            "https://pair?v=1&mac=$mac&pid=$pid&k=$k",
            "tray://pairing?v=1&mac=$mac&pid=$pid&k=$k",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=${k.dropLast(1)}",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=$k=",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=${k.dropLast(1)}%",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=${k.dropLast(1)}.",
            "tray://pair?v=1&mac=${Base64Url.encode(ByteArray(15))}&pid=$pid&k=$k",
            "tray://pair?v=1&mac=${Base64Url.encode(ByteArray(17))}&pid=$pid&k=$k",
            "tray://pair?v=1&mac=$mac&pid=${Base64Url.encode(ByteArray(32))}&k=$k",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=${Base64Url.encode(ByteArray(31))}",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=" + "a".repeat(600),
            "tray://pair?v=1&mac=$mac&pid=$pid&k=$k\n",
            "tray://pair?v=1&mac=$mac&pid=$pid&k=$k\u0000",
        )
        for (uri in bad) {
            val failure = failureOf { PairingUri.parse(uri) }
            assertEquals(FailureReason.INVALID_PAIRING_CODE, failure.reason)
        }
    }

    @Test
    fun `base64url decoder is strict`() {
        assertNull(Base64Url.decode("ab=", 1))
        assertNull(Base64Url.decode("a", 1))
        assertNull(Base64Url.decode("****", 3))
        assertNull(Base64Url.decode("YWJj", 4))
        assertNotNull(Base64Url.decode("YWJj", 3))
    }

    private fun failureOf(block: () -> Unit): ProtocolException {
        try {
            block()
        } catch (e: ProtocolException) {
            return e
        }
        fail("expected ProtocolException")
        throw AssertionError()
    }
}
