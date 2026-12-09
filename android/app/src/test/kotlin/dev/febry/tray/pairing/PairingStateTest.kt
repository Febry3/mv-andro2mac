package dev.febry.tray.pairing

import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.PairingOffer
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.SendResult
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingStateTest {
    private val offer = PairingOffer(
        macId = ByteArray(16) { (0x10 + it).toByte() },
        pairingId = ByteArray(16) { (0x40 + it).toByte() },
        key = ByteArray(32) { it.toByte() },
    )

    @Test
    fun `nothing is stored until a decrypted ok`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)

        // The caller is only allowed to call completePairing after the response.
        assertNull(prefs.value)
        assertEquals(0, keys.storedCount)

        val failure = state.completePairing(
            offer,
            macLabel = "Tray-1040",
            phoneLabel = "Pixel 10a",
            result = SendResult.Failed(FailureReason.PAIRING_EXPIRED),
        )
        assertEquals(FailureReason.PAIRING_EXPIRED, failure)
        assertNull(prefs.value)
        assertEquals(0, keys.storedCount)
        assertNull(state.current())
    }

    @Test
    fun `an ok stores the keystore key and non-secret pairing metadata`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)

        val failure = state.completePairing(offer, "Tray-1040", "Pixel 10a", SendResult.Ok)
        assertNull(failure)
        assertEquals(1, keys.storedCount)
        assertArrayEquals(offer.key, keys.rawKey)
        assertNotNull(prefs.value)
        assertArrayEquals(offer.macId, prefs.value!!.macId)
        assertArrayEquals(offer.pairingId, prefs.value!!.pairingId)
        assertEquals("Tray-1040", prefs.value!!.macLabel)
        assertEquals("Pixel 10a", prefs.value!!.phoneLabel)
        assertNotNull(state.current())
        assertTrue(state.isPaired())
    }

    @Test
    fun `a second successful pairing replaces the previous key and metadata`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)
        state.completePairing(offer, "Tray-1040", "Pixel", SendResult.Ok)

        val second = PairingOffer(
            macId = ByteArray(16) { (0x20 + it).toByte() },
            pairingId = ByteArray(16) { (0x50 + it).toByte() },
            key = ByteArray(32) { (it + 1).toByte() },
        )
        assertNull(state.completePairing(second, "Tray-2050", "Pixel 2", SendResult.Ok))
        assertArrayEquals(second.key, keys.rawKey)
        assertArrayEquals(second.macId, prefs.value!!.macId)
        assertArrayEquals(second.pairingId, prefs.value!!.pairingId)
        assertEquals("Tray-2050", prefs.value!!.macLabel)
        assertEquals(2, keys.storedCount)
    }

    @Test
    fun `keystore import failure leaves the phone unpaired`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore().apply { failStore = true }
        val state = PairingState(prefs, keys)

        val failure = state.completePairing(offer, "Tray-1040", "Pixel", SendResult.Ok)
        assertEquals(FailureReason.KEY_STORE_FAILED, failure)
        assertNull(prefs.value)
        assertFalse(state.isPaired())
    }

    @Test
    fun `metadata write failure removes the just imported key`() {
        val prefs = FakePrefs().apply { failWrite = true }
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)

        val failure = state.completePairing(offer, "Tray-1040", "Pixel", SendResult.Ok)
        assertEquals(FailureReason.KEY_STORE_FAILED, failure)
        assertTrue(keys.deleted)
        assertNull(keys.key)
        assertFalse(state.isPaired())
    }

    @Test
    fun `unpair deletes the key alias and clears prefs`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)
        state.completePairing(offer, "Tray-1040", "Pixel", SendResult.Ok)

        assertTrue(state.unpair())
        assertTrue(keys.deleted)
        assertNull(keys.key)
        assertNull(prefs.value)
        assertNull(state.current())
        assertFalse(state.isPaired())
    }

    @Test
    fun `metadata without a keystore key is treated as unpaired`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)
        state.completePairing(offer, "Tray-1040", "Pixel", SendResult.Ok)
        keys.key = null

        assertNull(state.current())
        assertFalse(state.isPaired())
    }

    @Test
    fun `unpair reports a failed alias deletion`() {
        val prefs = FakePrefs()
        val keys = FakeKeyStore()
        val state = PairingState(prefs, keys)
        state.completePairing(offer, "Tray-1040", "Pixel", SendResult.Ok)
        keys.failDelete = true

        assertFalse(state.unpair())
        assertNull(prefs.value)
        assertFalse(state.isPaired())
    }

    @Test
    fun `phone label is capped at 128 UTF-8 bytes without splitting characters`() {
        val long = "Pixel " + "🌍".repeat(100)
        val bytes = PhoneLabel.bytes(long)
        assertTrue(bytes.size <= 128)
        val text = bytes.toString(Protocol.UTF_8)
        assertFalse(text.contains('\uFFFD'))

        assertArrayEquals(
            "Android phone".toByteArray(Protocol.UTF_8),
            PhoneLabel.bytes(null),
        )
        assertArrayEquals(
            "Android phone".toByteArray(Protocol.UTF_8),
            PhoneLabel.bytes("   "),
        )
        assertArrayEquals(
            "Pixel 10a".toByteArray(Protocol.UTF_8),
            PhoneLabel.bytes(" Pixel 10a "),
        )
    }

    private class FakePrefs : PairingPrefs {
        var value: StoredPairing? = null
        var failWrite = false

        override fun read(): StoredPairing? = value

        override fun write(value: StoredPairing) {
            if (failWrite) throw IllegalStateException("disk full")
            this.value = value
        }

        override fun clear() {
            value = null
        }
    }

    private class FakeKeyStore : PairingKeyStore {
        var key: SecretKey? = null
        var rawKey: ByteArray? = null
        var storedCount = 0
        var failStore = false
        var failDelete = false
        var deleted = false

        override fun storeKey(key: ByteArray): Boolean {
            if (failStore) return false
            if (key.size != Protocol.PAIRING_KEY_BYTES) return false
            this.rawKey = key.copyOf()
            this.key = SecretKeySpec(key.copyOf(), "HmacSHA256")
            storedCount++
            deleted = false
            return true
        }

        override fun loadKey(): SecretKey? = key

        override fun hasKey(): Boolean = key != null

        override fun deleteKey(): Boolean {
            if (failDelete) return false
            key = null
            rawKey = null
            deleted = true
            return true
        }
    }
}
