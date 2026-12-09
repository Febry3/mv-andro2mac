package dev.febry.tray.protocol

import dev.febry.tray.testutil.VectorFile
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TestVectorTest {
    private val k = Hex.decode(VectorFile.string("inputs", "K"))
    private val pairingId = Hex.decode(VectorFile.string("inputs", "pairingId"))
    private val serverNonce = Hex.decode(VectorFile.string("inputs", "serverNonce"))
    private val clientNonce = Hex.decode(VectorFile.string("inputs", "clientNonce"))
    private val requestIv = Hex.decode(VectorFile.string("inputs", "requestIv"))
    private val headerJson = VectorFile.string("inputs", "headerJson")
    private val payload = VectorFile.string("inputs", "payloadUtf8").toByteArray(Protocol.UTF_8)
    private val c2sKey = Hex.decode(VectorFile.string("derivedKeys", "c2sKey"))
    private val s2cKey = Hex.decode(VectorFile.string("derivedKeys", "s2cKey"))

    @Test
    fun `kdf reproduces both derived keys`() {
        val secret = SecretKeySpec(k, "HmacSHA256")
        assertArrayEquals(c2sKey, Kdf.c2sKey(secret, serverNonce, clientNonce))
        assertArrayEquals(s2cKey, Kdf.s2cKey(secret, serverNonce, clientNonce))
        assertArrayEquals(
            Hex.decode(VectorFile.string("derivedKeys", "c2sKey")),
            Kdf.c2sKey(secret, serverNonce, clientNonce, JceHmac),
        )
    }

    @Test
    fun `request plaintext is exactly the vector header plus payload`() {
        val plaintext = RequestCodec.encode("text", "text/plain", payload)
        assertEquals(VectorFile.string("request", "plaintext"), Hex.encode(plaintext))
        assertEquals(headerJson, plaintext.copyOfRange(4, 4 + VectorFile.int("inputs", "headerLength")).toString(Protocol.UTF_8))
    }

    @Test
    fun `request prefix is exactly 68 bytes and matches the vector`() {
        val prefix = RequestCodec.buildPrefix(
            pairingId = pairingId,
            clientNonce = clientNonce,
            iv = requestIv,
            ctLen = VectorFile.int("request", "ctLen"),
        )
        assertEquals(68, prefix.size)
        assertEquals(VectorFile.string("request", "prefix68"), Hex.encode(prefix))
        assertEquals(VectorFile.int("request", "ctLen"), RequestCodec.readUInt32(prefix, 64))
    }

    @Test
    fun `request ciphertext and tag match the vector and decrypt back`() {
        val sealed = RequestCodec.seal(
            c2sKey = c2sKey,
            pairingId = pairingId,
            serverNonce = serverNonce,
            clientNonce = clientNonce,
            iv = requestIv,
            type = "text",
            mime = "text/plain",
            payload = payload,
        )
        assertEquals(VectorFile.string("request", "prefix68"), Hex.encode(sealed.prefix))
        assertEquals(
            VectorFile.string("request", "ciphertextAndTag"),
            Hex.encode(sealed.ciphertextAndTag),
        )

        val decoded = RequestCodec.open(c2sKey, serverNonce, sealed.prefix, sealed.ciphertextAndTag)
        assertEquals("text", decoded.header.type)
        assertEquals("text/plain", decoded.header.mime)
        assertEquals(5, decoded.header.length)
        assertArrayEquals(payload, decoded.payload)
        assertEquals(headerJson, decoded.headerJson)
    }

    @Test
    fun `response ciphertext matches the vector and decrypts to ok`() {
        val plaintext = ResponseCodec.encodeOk()
        assertEquals(
            VectorFile.string("response", "plaintextUtf8"),
            plaintext.toString(Protocol.UTF_8),
        )

        val sealed = ResponseCodec.seal(
            s2cKey = s2cKey,
            serverNonce = serverNonce,
            clientNonce = clientNonce,
            iv = Hex.decode(VectorFile.string("response", "iv")),
            plaintext = plaintext,
        )
        assertEquals(
            VectorFile.string("response", "ciphertextAndTag"),
            Hex.encode(sealed.ciphertextAndTag),
        )

        val prefix = sealed.prefix
        assertEquals(Protocol.RESPONSE_PREFIX_BYTES, prefix.size)
        assertEquals(
            plaintext.size + Protocol.TAG_BYTES,
            RequestCodec.readUInt32(prefix, 0),
        )
        assertEquals(ResponseMessage.Ok, ResponseCodec.open(s2cKey, serverNonce, clientNonce, prefix, sealed.ciphertextAndTag))
    }
}
