package dev.febry.tray.clipboard

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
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
import dev.febry.tray.protocol.PullResult
import dev.febry.tray.share.ImagePreview
import java.net.InetAddress
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fetches the latest non-sensitive text or image from the paired Mac over the
 * same authenticated local connection. Cached endpoint first, discovery fallback.
 */
internal class MacClipboardPuller(context: Context) {
    private val appContext = context.applicationContext
    private val pairings = AndroidPairing(appContext)
    private val discovery = MacDiscovery(appContext)
    private val transport = TrayTransport()
    private val endpoints = TrayEndpointStore(appContext)

    suspend fun pull(): PullResult {
        if (!LocalNetworkPermission.isGranted(appContext)) {
            return PullResult.Failed(FailureReason.PERMISSION_DENIED)
        }
        val paired = pairings.state.current()
            ?: return PullResult.Failed(FailureReason.NOT_PAIRED)
        val key = pairings.key()
            ?: return PullResult.Failed(FailureReason.KEY_STORE_FAILED)

        val cached = endpoints.read()
        if (cached != null) {
            val result = pullFrom(cached.first, cached.second, paired.pairingId, key)
            if (result !is PullResult.Failed) {
                Log.d(TAG, "pulled from cached endpoint")
                return result
            }
            if (result.reason != FailureReason.MAC_NOT_FOUND && result.reason != FailureReason.TIMEOUT) {
                Log.w(TAG, "pull failed: ${result.reason.code}")
                return result
            }
        }

        val found = try {
            discovery.discover(paired.macId, timeoutMs = DISCOVERY_TIMEOUT_MS)
        } finally {
            discovery.stop()
        }
        if (found !is DiscoveryResult.Found) {
            Log.w(TAG, "pull failed: ${FailureReason.MAC_NOT_FOUND.code}")
            return PullResult.Failed(FailureReason.MAC_NOT_FOUND)
        }
        val address = found.mac.host.hostAddress
            ?: return PullResult.Failed(FailureReason.MAC_NOT_FOUND)
        endpoints.write(address, found.mac.port)
        val result = pullFrom(address, found.mac.port, paired.pairingId, key)
        if (result is PullResult.Failed) {
            Log.w(TAG, "pull failed: ${result.reason.code}")
        }
        return result
    }

    private fun pullFrom(
        host: String,
        port: Int,
        pairingId: ByteArray,
        key: SecretKey,
    ): PullResult {
        val address = try {
            InetAddress.getByName(host)
        } catch (_: Exception) {
            return PullResult.Failed(FailureReason.MAC_NOT_FOUND, "bad_address")
        }
        return transport.pull(
            host = address,
            port = port,
            pairingId = pairingId,
            key = key,
        )
    }

    private companion object {
        const val TAG = "TrayPull"
        const val DISCOVERY_TIMEOUT_MS = 4_000L
    }
}

sealed interface MacPullItem {
    data class Text(val text: String, val copied: Boolean) : MacPullItem
    data class Image(
        val bytes: ByteArray,
        val mime: String,
        val preview: Bitmap?,
        val contentUri: Uri?,
        val savedToPhotos: Boolean = false,
    ) : MacPullItem
}

sealed interface ClipboardPullState {
    data object Idle : ClipboardPullState
    data object Pulling : ClipboardPullState
    data class Received(val item: MacPullItem) : ClipboardPullState
    data object Empty : ClipboardPullState
    data class Failed(val reason: FailureReason) : ClipboardPullState
}

internal class ClipboardPullController(
    context: Context,
    private val scope: CoroutineScope,
    private val puller: MacClipboardPuller = MacClipboardPuller(context),
) {
    private val appContext = context.applicationContext
    private var job: Job? = null

    var state: ClipboardPullState by mutableStateOf(ClipboardPullState.Idle)
        private set

    fun pull() {
        if (state is ClipboardPullState.Pulling) return
        state = ClipboardPullState.Pulling
        job = scope.launch(Dispatchers.IO) {
            val nextState = try {
                when (val result = puller.pull()) {
                    is PullResult.Text -> {
                        val copied = withContext(Dispatchers.Main.immediate) {
                            AndroidClipboardWriter.copyText(appContext, result.text)
                        }
                        ClipboardPullState.Received(MacPullItem.Text(result.text, copied))
                    }
                    is PullResult.Image -> {
                        val preview = ImagePreview.decode(result.bytes)
                        val uri = withContext(Dispatchers.Main.immediate) {
                            AndroidClipboardWriter.copyImage(appContext, result.bytes, result.mime)
                        }
                        ClipboardPullState.Received(
                            MacPullItem.Image(
                                bytes = result.bytes,
                                mime = result.mime,
                                preview = preview,
                                contentUri = uri,
                            ),
                        )
                    }
                    PullResult.Empty -> ClipboardPullState.Empty
                    is PullResult.Failed -> ClipboardPullState.Failed(result.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ClipboardPullState.Failed(FailureReason.REJECTED)
            }
            withContext(Dispatchers.Main.immediate) {
                state = nextState
            }
        }
    }

    fun copyAgain() {
        val current = state as? ClipboardPullState.Received ?: return
        when (val item = current.item) {
            is MacPullItem.Text -> {
                AndroidClipboardWriter.copyText(appContext, item.text)
            }
            is MacPullItem.Image -> {
                val uri = AndroidClipboardWriter.copyImage(appContext, item.bytes, item.mime)
                if (uri != null) {
                    state = ClipboardPullState.Received(item.copy(contentUri = uri))
                }
            }
        }
    }

    fun saveImageToPhotos() {
        val current = state as? ClipboardPullState.Received ?: return
        val image = current.item as? MacPullItem.Image ?: return
        if (image.savedToPhotos) return
        scope.launch(Dispatchers.IO) {
            val saved = AndroidClipboardWriter.saveImageToPhotos(appContext, image.bytes, image.mime)
            if (saved) {
                withContext(Dispatchers.Main.immediate) {
                    val latest = state as? ClipboardPullState.Received ?: return@withContext
                    val latestImg = latest.item as? MacPullItem.Image ?: return@withContext
                    state = ClipboardPullState.Received(latestImg.copy(savedToPhotos = true))
                }
            }
        }
    }

    fun reset() {
        job?.cancel()
        job = null
        state = ClipboardPullState.Idle
    }
}
