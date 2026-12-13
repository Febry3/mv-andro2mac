package dev.febry.tray.clipboard

import android.content.Context
import android.util.Log
import dev.febry.tray.LocalNetworkPermission
import dev.febry.tray.net.DiscoveryResult
import dev.febry.tray.net.MacDiscovery
import dev.febry.tray.net.TrayTransport
import dev.febry.tray.pairing.AndroidPairing
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.RequestRules
import dev.febry.tray.protocol.SendResult
import java.net.InetAddress
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Serializes automatic sends and drops older pending copies when the user
 * copies again while a send is in flight. Endpoint caching keeps the common
 * case fast; mDNS is only a fallback.
 */
internal class ClipboardSender(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val pairings = AndroidPairing(appContext)
    private val discovery = MacDiscovery(appContext)
    private val transport = TrayTransport()
    private val endpoints = TrayEndpointStore(appContext)
    private val prefs = TraySyncPrefs(appContext)

    private val queue = Channel<String>(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var lastText: String? = null
    private var lastOfferedAt = 0L
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            for (text in queue) {
                try {
                    sendNow(text)
                } catch (_: Exception) {
                    Log.w(TAG, "sync failed: ${FailureReason.REJECTED.code}")
                }
            }
        }
    }

    fun offer(text: String) {
        if (prefs.paused) return

        val now = System.currentTimeMillis()
        synchronized(this) {
            if (text == lastText && now - lastOfferedAt < DEDUPE_WINDOW_MS) return
            lastText = text
            lastOfferedAt = now
        }
        queue.trySend(text)
    }

    fun close() {
        discovery.stop()
        queue.close()
    }

    private suspend fun sendNow(text: String) {
        if (prefs.paused) return
        if (!LocalNetworkPermission.isGranted(appContext)) return

        val paired = pairings.state.current() ?: return
        val key = pairings.key() ?: return
        val payload = text.toByteArray(Protocol.UTF_8)
        if (payload.isEmpty() || payload.size > Protocol.MAX_TEXT_BYTES) return

        val cached = endpoints.read()
        if (cached != null) {
            val result = sendTo(cached.first, cached.second, paired.pairingId, key, payload)
            if (result is SendResult.Ok) {
                Log.d(TAG, "synced ${payload.size} bytes")
                return
            }
            val reason = (result as? SendResult.Failed)?.reason
            if (reason != FailureReason.MAC_NOT_FOUND && reason != FailureReason.TIMEOUT) {
                Log.w(TAG, "sync failed: ${reason?.code ?: "unknown"}")
                return
            }
        }

        val found = discovery.discover(paired.macId, timeoutMs = DISCOVERY_TIMEOUT_MS)
        if (found !is DiscoveryResult.Found) {
            Log.w(TAG, "sync failed: ${FailureReason.MAC_NOT_FOUND.code}")
            return
        }
        val address = found.mac.host.hostAddress ?: return
        endpoints.write(address, found.mac.port)
        val result = sendTo(address, found.mac.port, paired.pairingId, key, payload)
        if (result is SendResult.Ok) {
            Log.d(TAG, "synced ${payload.size} bytes")
        } else {
            Log.w(TAG, "sync failed: ${(result as? SendResult.Failed)?.reason?.code ?: "unknown"}")
        }
    }

    private fun sendTo(
        host: String,
        port: Int,
        pairingId: ByteArray,
        key: SecretKey,
        payload: ByteArray,
    ): SendResult {
        val address = try {
            InetAddress.getByName(host)
        } catch (_: Exception) {
            return SendResult.Failed(FailureReason.MAC_NOT_FOUND, "bad_address")
        }
        return transport.send(
            host = address,
            port = port,
            pairingId = pairingId,
            key = key,
            type = RequestRules.TYPE_TEXT,
            mime = RequestRules.MIME_TEXT,
            payload = payload,
        )
    }

    private companion object {
        const val TAG = "TraySync"
        const val DEDUPE_WINDOW_MS = 8_000L
        const val DISCOVERY_TIMEOUT_MS = 4_000L
    }
}
