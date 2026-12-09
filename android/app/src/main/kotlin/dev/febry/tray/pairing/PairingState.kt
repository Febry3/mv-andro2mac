package dev.febry.tray.pairing

import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.PairingOffer
import dev.febry.tray.protocol.SendResult
import javax.crypto.SecretKey

/** Non-secret pairing metadata kept in SharedPreferences. */
data class StoredPairing(
    val macId: ByteArray,
    val pairingId: ByteArray,
    val macLabel: String,
    val phoneLabel: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StoredPairing) return false
        return macId.contentEquals(other.macId) &&
            pairingId.contentEquals(other.pairingId) &&
            macLabel == other.macLabel &&
            phoneLabel == other.phoneLabel
    }

    override fun hashCode(): Int {
        var result = macId.contentHashCode()
        result = 31 * result + pairingId.contentHashCode()
        result = 31 * result + macLabel.hashCode()
        result = 31 * result + phoneLabel.hashCode()
        return result
    }
}

interface PairingPrefs {
    fun read(): StoredPairing?
    fun write(value: StoredPairing)
    fun clear()
}

/**
 * Keystore seam. The production implementation imports the pairing key as a
 * non-exportable Android Keystore HMAC key; tests use an in-memory fake.
 */
interface PairingKeyStore {
    /** Imports/copies the key. Returns false if the keystore rejected it. */
    fun storeKey(key: ByteArray): Boolean
    fun loadKey(): SecretKey?
    fun hasKey(): Boolean
    fun deleteKey(): Boolean
}

/**
 * Pairing state machine with no Android imports. The caller may only call
 * [completePairing] after a decrypted protocol response; nothing is stored until
 * that response is [SendResult.Ok].
 */
class PairingState(
    private val prefs: PairingPrefs,
    private val keys: PairingKeyStore,
) {
    fun current(): StoredPairing? {
        val stored = prefs.read() ?: return null
        if (!keys.hasKey() || keys.loadKey() == null) return null
        return stored
    }

    fun isPaired(): Boolean = current() != null

    /**
     * @return null on success, otherwise the failure to show. On any failure the
     * keystore and prefs are left without a new pairing (best effort cleanup).
     */
    fun completePairing(
        offer: PairingOffer,
        macLabel: String,
        phoneLabel: String,
        result: SendResult,
    ): FailureReason? {
        if (result is SendResult.Failed) return result.reason
        if (result !is SendResult.Ok) return FailureReason.REJECTED

        val stored = StoredPairing(
            macId = offer.macId.copyOf(),
            pairingId = offer.pairingId.copyOf(),
            macLabel = macLabel,
            phoneLabel = phoneLabel,
        )
        val storedKey = try {
            keys.storeKey(offer.key)
        } catch (_: Exception) {
            false
        }
        if (!storedKey) {
            runCatching { keys.deleteKey() }
            return FailureReason.KEY_STORE_FAILED
        }
        return try {
            prefs.write(stored)
            null
        } catch (_: Exception) {
            runCatching { keys.deleteKey() }
            runCatching { prefs.clear() }
            FailureReason.KEY_STORE_FAILED
        }
    }

    /** @return true when the keystore alias was deleted or was already absent. */
    fun unpair(): Boolean {
        val deleted = runCatching { keys.deleteKey() }.getOrDefault(false)
        runCatching { prefs.clear() }
        return deleted
    }
}

/** UTF-8 phone label, capped at 128 bytes on a code-point boundary. */
object PhoneLabel {
    fun bytes(model: String?): ByteArray {
        val source = model?.trim()?.takeIf { it.isNotEmpty() } ?: "Android phone"
        val out = StringBuilder()
        var bytes = 0
        var index = 0
        while (index < source.length) {
            val codePoint = source.codePointAt(index)
            val piece = String(Character.toChars(codePoint))
            val pieceBytes = piece.toByteArray(dev.febry.tray.protocol.Protocol.UTF_8).size
            if (bytes + pieceBytes > 128) break
            out.append(piece)
            bytes += pieceBytes
            index += Character.charCount(codePoint)
        }
        val text = out.toString().ifEmpty { "Android phone" }
        return text.toByteArray(dev.febry.tray.protocol.Protocol.UTF_8)
    }
}
