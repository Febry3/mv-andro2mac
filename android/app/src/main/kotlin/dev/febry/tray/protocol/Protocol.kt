package dev.febry.tray.protocol

import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Tray protocol v1 constants. Every value here comes from protocol/protocol.md.
 * Nothing in this package may import Android classes so the whole core runs in
 * plain JVM unit tests.
 */
object Protocol {
    const val VERSION = 1

    const val MAGIC_SIZE = 4
    const val PAIRING_KEY_BYTES = 32
    const val PAIRING_ID_BYTES = 16
    const val NONCE_BYTES = 32
    const val AES_KEY_BYTES = 32
    const val IV_BYTES = 12
    const val TAG_BYTES = 16

    const val GREETING_BYTES = MAGIC_SIZE + NONCE_BYTES // 36
    const val REQUEST_PREFIX_BYTES = MAGIC_SIZE + PAIRING_ID_BYTES + NONCE_BYTES + IV_BYTES + 4 // 68
    const val RESPONSE_PREFIX_BYTES = 4 + IV_BYTES // 16

    const val MIN_HEADER_BYTES = 2
    const val MAX_HEADER_BYTES = 4096
    const val MAX_TEXT_BYTES = 1 * 1024 * 1024 // 1 MiB
    const val MAX_IMAGE_BYTES = 20 * 1024 * 1024 // 20 MiB
    const val MAX_PAIR_LABEL_BYTES = 128
    const val MAX_PULL_PAYLOAD_BYTES = 0
    const val MAX_RESPONSE_CIPHERTEXT_BYTES = 4096
    const val MAX_IMAGE_PIXELS = 50_000_000L

    /** 4 + 4096 + 20 MiB + 16 = 20,975,636. */
    const val MAX_REQUEST_CIPHERTEXT_BYTES =
        4 + MAX_HEADER_BYTES + MAX_IMAGE_BYTES + TAG_BYTES

    const val MAX_PULL_RESPONSE_CIPHERTEXT_BYTES =
        4 + MAX_HEADER_BYTES + MAX_IMAGE_BYTES + TAG_BYTES

    const val MIN_REQUEST_CIPHERTEXT_BYTES = 4 + MIN_HEADER_BYTES + TAG_BYTES
    const val MIN_PULL_RESPONSE_CIPHERTEXT_BYTES = 4 + MIN_HEADER_BYTES + TAG_BYTES

    const val CONNECT_TIMEOUT_MS = 10_000
    const val IDLE_READ_TIMEOUT_MS = 10_000
    const val WHOLE_CONNECTION_TIMEOUT_MS = 60_000
    const val DISCOVERY_TIMEOUT_MS = 10_000

    const val SERVICE_TYPE = "_tray._tcp."

    val MAGIC: ByteArray
        get() = byteArrayOf('C'.code.toByte(), 'L'.code.toByte(), 'P'.code.toByte(), '1'.code.toByte())

    val UTF_8 = StandardCharsets.UTF_8
}

/** Stable, phone-facing failure codes plus their plain-language copy. */
enum class FailureReason(
    val code: String,
    val title: String,
    val message: String,
) {
    NOT_PAIRED(
        "not_paired",
        "Not paired",
        "This phone is not paired with a Mac yet. Open Tray and pair with your Mac first.",
    ),
    MAC_NOT_FOUND(
        "mac_not_found",
        "Mac not found",
        "No Tray Mac was found on this Wi-Fi. Make sure Tray is running on your Mac and both devices are on the same network.",
    ),
    PERMISSION_DENIED(
        "permission_denied",
        "Local network permission denied",
        "Android blocked local network access. Allow it for Tray in Settings, then try again.",
    ),
    TOO_LARGE(
        "too_large",
        "Too large to send",
        "Text is limited to 1 MiB and images to 20 MiB or 50 megapixels. Try a smaller item.",
    ),
    UNSUPPORTED_TYPE(
        "unsupported_type",
        "Unsupported type",
        "Tray can send plain text and PNG, JPEG, WebP or HEIC images. That item is not one of those.",
    ),
    UNSUPPORTED_SOURCE(
        "unsupported_source",
        "Can't read that item",
        "Only content shared from other apps can be sent. Share it from the app that owns it.",
    ),
    TIMEOUT(
        "timeout",
        "Timed out",
        "The connection timed out. Check that your Mac is awake and on the same Wi-Fi, then try again.",
    ),
    REJECTED(
        "rejected",
        "Rejected",
        "The Mac rejected this request, so nothing was copied. Pair again to restore a trusted connection.",
    ),
    PAIRING_EXPIRED(
        "pairing_expired",
        "Pairing code expired",
        "That pairing code has expired. Show a new code on your Mac and scan it again.",
    ),
    PAIRING_REUSED(
        "pairing_reused",
        "Pairing code already used",
        "That pairing code was already used. Show a new code on your Mac and scan it again.",
    ),
    INVALID_PAYLOAD(
        "invalid_payload",
        "The Mac couldn't accept that item",
        "The Mac could not validate that item. Nothing was copied. Try again or pair again if it keeps happening.",
    ),
    CLIPBOARD_FAILED(
        "clipboard_failed",
        "The Mac couldn't copy that",
        "The Mac was reached but could not write to its clipboard. Nothing was copied. Try again.",
    ),
    INVALID_RESPONSE(
        "invalid_response",
        "Unexpected response from the Mac",
        "The Mac sent a response Tray did not understand. Nothing was copied. Pair again if this continues.",
    ),
    INVALID_PAIRING_CODE(
        "invalid_pairing_code",
        "Not a valid Tray pairing code",
        "That QR code is not a Tray pairing code. Show the code in the Tray app on your Mac and scan it again.",
    ),
    LOCAL_READ_FAILED(
        "local_read_failed",
        "Couldn't read that item",
        "Tray could not read the shared item. Try sharing it again from the original app.",
    ),
    KEY_STORE_FAILED(
        "keystore_failed",
        "Couldn't save the pairing securely",
        "This phone could not store the pairing key in its secure keystore, so pairing was not saved.",
    ),
    SCANNER_UNAVAILABLE(
        "scanner_unavailable",
        "QR scanner unavailable",
        "Tray couldn't start the camera on this phone. Make sure nothing else is using it, then try again.",
    ),
    SCANNER_PERMISSION_DENIED(
        "scanner_permission_denied",
        "Camera permission denied",
        "Android blocked the scanner's camera access. Allow camera access for Tray in Android settings, then try again.",
    ),
    SCANNER_FAILED(
        "scanner_failed",
        "Scanner didn't finish",
        "The QR scanner closed before a code was read. Tap Scan again.",
    ),
    MAC_CLIPBOARD_EMPTY(
        "mac_clipboard_empty",
        "Nothing on your Mac clipboard",
        "Copy text or an image on your Mac first (passwords and sensitive clips are skipped), then try again.",
    ),
    ;

    companion object {
        fun fromProtocolCode(code: String): FailureReason? = when (code) {
            "unsupported_type" -> UNSUPPORTED_TYPE
            "invalid_payload" -> INVALID_PAYLOAD
            "clipboard_failed" -> CLIPBOARD_FAILED
            "pairing_expired" -> PAIRING_EXPIRED
            "pairing_reused" -> PAIRING_REUSED
            else -> null
        }
    }
}

class ProtocolException(
    val reason: FailureReason,
    detail: String? = null,
) : Exception(detail ?: reason.code)

/** Hex helpers used for prefs and tests. Never used for logging secret material. */
object Hex {
    private const val DIGITS = "0123456789abcdef"

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            out.append(DIGITS[v ushr 4]).append(DIGITS[v and 0x0f])
        }
        return out.toString()
    }

    fun decode(text: String): ByteArray {
        require(text.length % 2 == 0) { "hex length" }
        val out = ByteArray(text.length / 2)
        for (i in out.indices) {
            val hi = digit(text[2 * i])
            val lo = digit(text[2 * i + 1])
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun digit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> throw IllegalArgumentException("hex digit")
    }
}

/** Unpadded base64url. Used by the QR payload, Bonjour TXT and prefs. */
object Base64Url {
    private val ALPHABET = Regex("^[A-Za-z0-9_-]*$")

    fun encode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    /** Strict decode: unpadded base64url only, and the decoded size must match. */
    fun decode(text: String, expectedBytes: Int): ByteArray? {
        if (text.length > 512) return null
        if (!ALPHABET.matches(text)) return null
        if (text.length % 4 == 1) return null
        val padded = text + "=".repeat((4 - text.length % 4) % 4)
        val decoded = try {
            Base64.getUrlDecoder().decode(padded)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (decoded.size != expectedBytes) return null
        return decoded
    }
}
