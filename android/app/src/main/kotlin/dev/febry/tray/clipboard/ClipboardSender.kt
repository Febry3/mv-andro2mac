package dev.febry.tray.clipboard

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sends one text or image payload over the same authenticated local connection
 * as the share sheet. Endpoint caching keeps the common case fast; mDNS/UDP
 * discovery is only a fallback.
 */
internal class ClipboardSender(context: Context) {
    private val appContext = context.applicationContext
    private val pairings = AndroidPairing(appContext)
    private val discovery = MacDiscovery(appContext)
    private val transport = TrayTransport()
    private val endpoints = TrayEndpointStore(appContext)

    suspend fun send(text: String): SendResult {
        val payload = text.toByteArray(Protocol.UTF_8)
        if (payload.isEmpty()) return SendResult.Failed(FailureReason.UNSUPPORTED_TYPE)
        if (payload.size > Protocol.MAX_TEXT_BYTES) {
            return SendResult.Failed(FailureReason.TOO_LARGE)
        }
        return sendItem(RequestRules.TYPE_TEXT, RequestRules.MIME_TEXT, payload)
    }

    suspend fun sendImage(bytes: ByteArray, mime: String): SendResult {
        if (bytes.isEmpty()) return SendResult.Failed(FailureReason.LOCAL_READ_FAILED)
        if (mime !in RequestRules.IMAGE_MIMES) {
            return SendResult.Failed(FailureReason.UNSUPPORTED_TYPE)
        }
        if (bytes.size > Protocol.MAX_IMAGE_BYTES) {
            return SendResult.Failed(FailureReason.TOO_LARGE)
        }
        return sendItem(RequestRules.TYPE_IMAGE, mime, bytes)
    }

    private suspend fun sendItem(type: String, mime: String, payload: ByteArray): SendResult {
        if (!LocalNetworkPermission.isGranted(appContext)) {
            return SendResult.Failed(FailureReason.PERMISSION_DENIED)
        }
        val paired = pairings.state.current()
            ?: return SendResult.Failed(FailureReason.NOT_PAIRED)
        val key = pairings.key()
            ?: return SendResult.Failed(FailureReason.KEY_STORE_FAILED)

        val cached = endpoints.read()
        if (cached != null) {
            val result = sendTo(cached.first, cached.second, paired.pairingId, key, type, mime, payload)
            if (result is SendResult.Ok) {
                Log.d(TAG, "synced ${payload.size} bytes ($type)")
                return result
            }
            val reason = (result as? SendResult.Failed)?.reason
            if (reason != FailureReason.MAC_NOT_FOUND && reason != FailureReason.TIMEOUT) {
                Log.w(TAG, "sync failed: ${reason?.code ?: "unknown"}")
                return result
            }
        }

        val found = try {
            discovery.discover(paired.macId, timeoutMs = DISCOVERY_TIMEOUT_MS)
        } finally {
            discovery.stop()
        }
        if (found !is DiscoveryResult.Found) {
            Log.w(TAG, "sync failed: ${FailureReason.MAC_NOT_FOUND.code}")
            return SendResult.Failed(FailureReason.MAC_NOT_FOUND)
        }
        val address = found.mac.host.hostAddress
            ?: return SendResult.Failed(FailureReason.MAC_NOT_FOUND)
        endpoints.write(address, found.mac.port)
        val result = sendTo(address, found.mac.port, paired.pairingId, key, type, mime, payload)
        if (result is SendResult.Ok) {
            Log.d(TAG, "synced ${payload.size} bytes ($type)")
        } else {
            Log.w(TAG, "sync failed: ${(result as? SendResult.Failed)?.reason?.code ?: "unknown"}")
        }
        return result
    }

    private fun sendTo(
        host: String,
        port: Int,
        pairingId: ByteArray,
        key: SecretKey,
        type: String,
        mime: String,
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
            type = type,
            mime = mime,
            payload = payload,
        )
    }

    private companion object {
        const val TAG = "TraySync"
        const val DISCOVERY_TIMEOUT_MS = 4_000L
    }
}

/** User-facing result of an explicit clipboard send. */
sealed interface ClipboardOutcome {
    val title: String
    val message: String

    data object Sent : ClipboardOutcome {
        override val title = "Sent to your Mac"
        override val message = "Tray copied it on your Mac. Press \u2318V there to paste."
    }

    data object Empty : ClipboardOutcome {
        override val title = "Nothing to send"
        override val message = "Copy text or an image on this phone, then tap Send again."
    }

    data object Sensitive : ClipboardOutcome {
        override val title = "Sensitive clip skipped"
        override val message = "Tray never sends passwords or clips an app marks as sensitive."
    }

    data object Unsupported : ClipboardOutcome {
        override val title = "Unsupported clip"
        override val message = "Tray sends plain text and PNG, JPEG, WebP or HEIC images."
    }

    data class Failed(val reason: FailureReason) : ClipboardOutcome {
        override val title get() = reason.title
        override val message get() = reason.message
    }
}

sealed interface ClipboardSendState {
    data object Idle : ClipboardSendState
    data object Sending : ClipboardSendState
    data class Finished(val outcome: ClipboardOutcome) : ClipboardSendState
}

/**
 * Coordinates one explicit clipboard send. [send] must be called while Tray has
 * window focus so Android allows the clipboard read.
 */
internal class ClipboardSendController(
    context: Context,
    private val scope: CoroutineScope,
    private val sender: ClipboardSender = ClipboardSender(context),
) {
    private val appContext = context.applicationContext
    private var job: Job? = null

    var state: ClipboardSendState by mutableStateOf(ClipboardSendState.Idle)
        private set

    fun send() {
        if (state is ClipboardSendState.Sending) return
        when (val read = ClipboardReader.read(appContext)) {
            is ClipboardRead.Text -> launchSend { sender.send(read.text) }
            is ClipboardRead.Image -> launchSend { sender.sendImage(read.bytes, read.mime) }
            ClipboardRead.Empty -> state = ClipboardSendState.Finished(ClipboardOutcome.Empty)
            ClipboardRead.Sensitive -> state = ClipboardSendState.Finished(ClipboardOutcome.Sensitive)
            ClipboardRead.Unsupported -> state = ClipboardSendState.Finished(ClipboardOutcome.Unsupported)
            ClipboardRead.TooLarge ->
                state = ClipboardSendState.Finished(ClipboardOutcome.Failed(FailureReason.TOO_LARGE))
        }
    }

    fun sendText(text: String) {
        if (state is ClipboardSendState.Sending) return
        when (val classified = ClipboardTextPolicy.classify(text, sensitive = false)) {
            is ClipboardRead.Text -> launchSend { sender.send(classified.text) }
            ClipboardRead.Empty -> state = ClipboardSendState.Finished(ClipboardOutcome.Empty)
            ClipboardRead.TooLarge ->
                state = ClipboardSendState.Finished(ClipboardOutcome.Failed(FailureReason.TOO_LARGE))
            else -> state = ClipboardSendState.Finished(ClipboardOutcome.Unsupported)
        }
    }

    private fun launchSend(block: suspend () -> SendResult) {
        state = ClipboardSendState.Sending
        job = scope.launch(Dispatchers.IO) {
            val outcome = try {
                when (val result = block()) {
                    SendResult.Ok -> ClipboardOutcome.Sent
                    is SendResult.Failed -> ClipboardOutcome.Failed(result.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ClipboardOutcome.Failed(FailureReason.REJECTED)
            }
            withContext(Dispatchers.Main.immediate) {
                state = ClipboardSendState.Finished(outcome)
            }
        }
    }

    fun reset() {
        job?.cancel()
        job = null
        state = ClipboardSendState.Idle
    }
}
