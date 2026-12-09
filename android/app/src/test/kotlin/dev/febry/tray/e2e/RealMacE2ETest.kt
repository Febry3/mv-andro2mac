package dev.febry.tray.e2e

import dev.febry.tray.net.TrayTransport
import dev.febry.tray.protocol.Hex
import dev.febry.tray.protocol.SendResult
import java.net.InetAddress
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in cross-platform check: runs the real Android transport against a running
 * Mac app that already holds the matching pairing key.
 *
 * The normal JVM suite skips this. To run it, provision the Mac's Keychain item
 * with the same key/pairing ID and set:
 *
 *   TRAY_E2E_HOST, TRAY_E2E_PORT, TRAY_E2E_KEY_HEX, TRAY_E2E_PID_HEX
 *
 * No secrets are stored in this file.
 */
class RealMacE2ETest {
    @Test
    fun `android client sends text to a live Mac`() {
        val host = System.getenv("TRAY_E2E_HOST")
        val port = System.getenv("TRAY_E2E_PORT")?.toIntOrNull()
        val keyHex = System.getenv("TRAY_E2E_KEY_HEX")
        val pidHex = System.getenv("TRAY_E2E_PID_HEX")
        assumeTrue(
            "set TRAY_E2E_HOST/PORT/KEY_HEX/PID_HEX to run the live Mac check",
            host != null && port != null && keyHex != null && pidHex != null,
        )

        val key = SecretKeySpec(Hex.decode(keyHex!!), "HmacSHA256")
        val text = "Android Tray client E2E 👋"
        val result = TrayTransport().send(
            host = InetAddress.getByName(host!!),
            port = port!!,
            pairingId = Hex.decode(pidHex!!),
            key = key,
            type = "text",
            mime = "text/plain",
            payload = text.toByteArray(Charsets.UTF_8),
        )
        assertEquals(SendResult.Ok, result)
    }
}
