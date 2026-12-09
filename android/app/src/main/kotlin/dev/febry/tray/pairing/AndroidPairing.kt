package dev.febry.tray.pairing

import android.content.Context
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import dev.febry.tray.protocol.Base64Url
import dev.febry.tray.protocol.Protocol
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

const val PAIRING_KEYSTORE_ALIAS = "tray-pairing-v1"
const val PAIRING_PREFS_NAME = "tray_pairing_v1"

/** SharedPreferences holds only non-secret display/pairing identifiers. */
class AndroidPairingPrefs(context: Context) : PairingPrefs {
    private val prefs = context.applicationContext.getSharedPreferences(PAIRING_PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(): StoredPairing? {
        val mac = prefs.getString(KEY_MAC, null) ?: return null
        val pid = prefs.getString(KEY_PID, null) ?: return null
        return try {
            StoredPairing(
                macId = Base64Url.decode(mac, Protocol.PAIRING_ID_BYTES) ?: return null,
                pairingId = Base64Url.decode(pid, Protocol.PAIRING_ID_BYTES) ?: return null,
                macLabel = prefs.getString(KEY_MAC_LABEL, null)?.takeIf { it.isNotBlank() } ?: "Mac",
                phoneLabel = prefs.getString(KEY_PHONE_LABEL, null)?.takeIf { it.isNotBlank() } ?: "This phone",
            )
        } catch (_: Exception) {
            null
        }
    }

    override fun write(value: StoredPairing) {
        if (value.macId.size != Protocol.PAIRING_ID_BYTES || value.pairingId.size != Protocol.PAIRING_ID_BYTES) {
            throw IllegalArgumentException("pairing metadata size")
        }
        val ok = prefs.edit()
            .putString(KEY_MAC, Base64Url.encode(value.macId))
            .putString(KEY_PID, Base64Url.encode(value.pairingId))
            .putString(KEY_MAC_LABEL, value.macLabel)
            .putString(KEY_PHONE_LABEL, value.phoneLabel)
            .commit()
        if (!ok) throw IllegalStateException("prefs write failed")
    }

    override fun clear() {
        prefs.edit().clear().commit()
    }

    companion object {
        private const val KEY_MAC = "mac_id"
        private const val KEY_PID = "pairing_id"
        private const val KEY_MAC_LABEL = "mac_label"
        private const val KEY_PHONE_LABEL = "phone_label"
    }
}

/**
 * Imports the 32-byte pairing key as a non-exportable Android Keystore
 * HMAC-SHA256 key. There is deliberately no plaintext fallback: if the import
 * fails, pairing fails with a readable error.
 */
class KeystorePairingKeyStore : PairingKeyStore {
    private val lock = Any()

    override fun storeKey(key: ByteArray): Boolean = synchronized(lock) {
        if (key.size != Protocol.PAIRING_KEY_BYTES) return false
        return try {
            val store = loadStore()
            if (store.containsAlias(PAIRING_KEYSTORE_ALIAS)) {
                store.deleteEntry(PAIRING_KEYSTORE_ALIAS)
            }
            val protection = KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
            val secret = SecretKeySpec(key.copyOf(), "HmacSHA256")
            store.setEntry(
                PAIRING_KEYSTORE_ALIAS,
                KeyStore.SecretKeyEntry(secret),
                protection,
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun loadKey(): SecretKey? = synchronized(lock) {
        try {
            val store = loadStore()
            store.getKey(PAIRING_KEYSTORE_ALIAS, null) as? SecretKey
        } catch (_: Exception) {
            null
        }
    }

    override fun hasKey(): Boolean = synchronized(lock) {
        try {
            loadStore().containsAlias(PAIRING_KEYSTORE_ALIAS)
        } catch (_: Exception) {
            false
        }
    }

    override fun deleteKey(): Boolean = synchronized(lock) {
        try {
            val store = loadStore()
            if (store.containsAlias(PAIRING_KEYSTORE_ALIAS)) {
                store.deleteEntry(PAIRING_KEYSTORE_ALIAS)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun loadStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}

/** Convenience bundle used by the activity; tests build PairingState directly. */
class AndroidPairing(
    context: Context,
) {
    private val prefs = AndroidPairingPrefs(context)
    private val keys = KeystorePairingKeyStore()

    val state = PairingState(prefs, keys)

    fun key(): SecretKey? = keys.loadKey()
}
