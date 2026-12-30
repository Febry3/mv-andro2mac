package dev.febry.tray

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.febry.tray.clipboard.TrayEndpointStore
import dev.febry.tray.net.DiscoveryResult
import dev.febry.tray.net.MacDiscovery
import dev.febry.tray.net.TrayTransport
import dev.febry.tray.pairing.AndroidPairing
import dev.febry.tray.pairing.StoredPairing
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.ProtocolException
import dev.febry.tray.protocol.RequestRules
import dev.febry.tray.protocol.SendResult
import dev.febry.tray.share.AndroidContentAccess
import dev.febry.tray.share.ImagePreview
import dev.febry.tray.share.ShareItem
import dev.febry.tray.share.ShareReader
import java.net.InetAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ShareContent {
    data class Text(val value: String) : ShareContent
    data class Image(val bytes: ByteArray, val mime: String, val preview: Bitmap?) : ShareContent
}

data class ShareUiState(
    val loading: Boolean = true,
    val content: ShareContent? = null,
    val sending: Boolean = false,
    val sent: Boolean = false,
    val failure: FailureReason? = null,
    val pairedName: String? = null,
)

/**
 * Share screen state holder. Reading and sending happen off the main thread, but
 * sending only ever starts from an explicit Send tap.
 */
class ShareController(
    context: Context,
    private val scope: CoroutineScope,
    private val hasLocalNetworkPermission: () -> Boolean,
    private val requestLocalNetworkPermission: () -> Unit,
) {
    private val pairings = AndroidPairing(context)
    private val discovery = MacDiscovery(context)
    private val transport = TrayTransport()
    private val endpoints = TrayEndpointStore(context.applicationContext)
    private val reader = ShareReader(
        access = AndroidContentAccess(context),
        ownAuthorities = setOf(
            "${context.packageName}.fileprovider",
            context.packageName,
        ),
    )

    private var sendJob: Job? = null
    private var pendingPermissionSend = false

    var state: ShareUiState by mutableStateOf(ShareUiState())
        private set

    fun loadText(text: CharSequence?) {
        scope.launch(Dispatchers.IO) {
            try {
                val item = reader.readText(text)
                publish { it.copy(loading = false, content = ShareContent.Text(item.text)) }
            } catch (e: ProtocolException) {
                failPreparation(e.reason)
            } catch (_: Exception) {
                failPreparation(FailureReason.LOCAL_READ_FAILED)
            }
        }
    }

    fun loadImage(uri: String?, intentMime: String?) {
        scope.launch(Dispatchers.IO) {
            try {
                val item = reader.readImage(uri, intentMime)
                val preview = ImagePreview.decode(item.bytes)
                publish {
                    it.copy(
                        loading = false,
                        content = ShareContent.Image(item.bytes, item.mime, preview),
                    )
                }
            } catch (e: ProtocolException) {
                failPreparation(e.reason)
            } catch (_: Exception) {
                failPreparation(FailureReason.LOCAL_READ_FAILED)
            }
        }
    }

    fun failPreparation(reason: FailureReason) {
        scope.launch(Dispatchers.Main.immediate) {
            state = state.copy(loading = false, failure = reason)
        }
    }

    fun send() {
        val content = state.content ?: return
        if (state.sending || state.sent) return
        val paired = pairings.state.current()
        if (paired == null) {
            state = state.copy(failure = FailureReason.NOT_PAIRED)
            return
        }
        if (!hasLocalNetworkPermission()) {
            pendingPermissionSend = true
            requestLocalNetworkPermission()
            return
        }
        sendNow(content)
    }

    fun onLocalNetworkPermissionResult(granted: Boolean) {
        if (!pendingPermissionSend) return
        pendingPermissionSend = false
        if (!granted) {
            state = state.copy(failure = FailureReason.PERMISSION_DENIED)
            return
        }
        state.content?.let { sendNow(it) }
    }

    private fun sendNow(content: ShareContent) {
        if (state.sending) return
        state = state.copy(sending = true, failure = null)
        sendJob = scope.launch(Dispatchers.IO) {
            try {
                val paired: StoredPairing? = pairings.state.current()
                val key = pairings.key()
                if (paired == null || key == null) {
                    publish { it.copy(sending = false, failure = FailureReason.NOT_PAIRED) }
                    return@launch
                }
                val (type, mime, payload) = when (content) {
                    is ShareContent.Text -> Triple(
                        RequestRules.TYPE_TEXT,
                        RequestRules.MIME_TEXT,
                        content.value.toByteArray(dev.febry.tray.protocol.Protocol.UTF_8),
                    )
                    is ShareContent.Image -> Triple(
                        RequestRules.TYPE_IMAGE,
                        content.mime,
                        content.bytes,
                    )
                }

                val cached = endpoints.read()
                var result: SendResult? = null
                if (cached != null) {
                    val address = try {
                        InetAddress.getByName(cached.first)
                    } catch (_: Exception) {
                        null
                    }
                    if (address != null) {
                        val attempt = transport.send(
                            host = address,
                            port = cached.second,
                            pairingId = paired.pairingId,
                            key = key,
                            type = type,
                            mime = mime,
                            payload = payload,
                        )
                        val reason = (attempt as? SendResult.Failed)?.reason
                        if (attempt is SendResult.Ok ||
                            (reason != FailureReason.MAC_NOT_FOUND && reason != FailureReason.TIMEOUT)
                        ) {
                            result = attempt
                        }
                    }
                }

                if (result == null) {
                    val found = discovery.discover(paired.macId)
                    if (found !is DiscoveryResult.Found) {
                        publish { it.copy(sending = false, failure = FailureReason.MAC_NOT_FOUND) }
                        return@launch
                    }
                    found.mac.host.hostAddress?.let { endpoints.write(it, found.mac.port) }
                    result = transport.send(
                        host = found.mac.host,
                        port = found.mac.port,
                        pairingId = paired.pairingId,
                        key = key,
                        type = type,
                        mime = mime,
                        payload = payload,
                    )
                }
                when (result) {
                    SendResult.Ok -> publish {
                        it.copy(sending = false, sent = true, failure = null, pairedName = paired.macLabel)
                    }
                    is SendResult.Failed -> {
                        publish { it.copy(sending = false, failure = result.reason) }
                        Log.w(TAG, "send failed: ${result.reason.code}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                publish { it.copy(sending = false, failure = FailureReason.REJECTED) }
                Log.w(TAG, "send failed: ${FailureReason.REJECTED.code}")
            }
        }
    }

    fun onPause() {
        discovery.stop()
        if (state.sending) {
            sendJob?.cancel()
            sendJob = null
            state = state.copy(sending = false, failure = FailureReason.TIMEOUT)
        }
    }

    fun onDestroy() {
        sendJob?.cancel()
        discovery.stop()
    }

    private suspend fun publish(transform: (ShareUiState) -> ShareUiState) {
        withContext(Dispatchers.Main.immediate) {
            state = transform(state)
        }
    }

    private companion object {
        const val TAG = "Tray"
    }
}
