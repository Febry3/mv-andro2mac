package dev.febry.tray

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.febry.tray.net.DiscoveryResult
import dev.febry.tray.net.MacDiscovery
import dev.febry.tray.net.TrayTransport
import dev.febry.tray.clipboard.TrayAccessibilityService
import dev.febry.tray.clipboard.TrayEndpointStore
import dev.febry.tray.clipboard.TraySyncPrefs
import dev.febry.tray.pairing.AndroidPairing
import dev.febry.tray.pairing.PhoneLabel
import dev.febry.tray.pairing.StoredPairing
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.PairingOffer
import dev.febry.tray.protocol.PairingUri
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.ProtocolException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TrayScreen { HOME, PAIRING }

sealed interface DiscoveryUi {
    data object Idle : DiscoveryUi
    data object Searching : DiscoveryUi
    data class Found(val serviceName: String) : DiscoveryUi
    data object NotFound : DiscoveryUi
    data class Failed(val reason: FailureReason) : DiscoveryUi
}

sealed interface PairingUi {
    data object Idle : PairingUi
    data object Scanning : PairingUi
    data object Looking : PairingUi
    data object Pairing : PairingUi
    data class Success(val macLabel: String) : PairingUi
    data class Failed(val reason: FailureReason) : PairingUi
}

data class TrayUiState(
    val screen: TrayScreen = TrayScreen.HOME,
    val paired: StoredPairing? = null,
    val discovery: DiscoveryUi = DiscoveryUi.Idle,
    val pairing: PairingUi = PairingUi.Idle,
    val busy: Boolean = false,
    val homeFailure: FailureReason? = null,
    val clipboardSyncEnabled: Boolean = false,
    val clipboardSyncPaused: Boolean = false,
)

/**
 * Small in-activity state holder. No navigation library, no ViewModel: the
 * activity owns the scope and asks for discovery to stop on pause.
 */
class TrayController(
    context: Context,
    private val scope: CoroutineScope,
    private val hasLocalNetworkPermission: () -> Boolean,
    private val requestLocalNetworkPermission: () -> Unit,
) {
    private val pairings = AndroidPairing(context)
    private val discovery = MacDiscovery(context)
    private val transport = TrayTransport()
    private val appContext = context.applicationContext
    private val endpoints = TrayEndpointStore(appContext)
    private val syncPrefs = TraySyncPrefs(appContext)

    private val phoneLabelBytes = PhoneLabel.bytes(Build.MODEL)
    private val phoneLabelText = phoneLabelBytes.toString(Protocol.UTF_8)

    private var discoveryJob: Job? = null
    private var pairingJob: Job? = null
    private var pending: PendingAction? = null

    var state: TrayUiState by mutableStateOf(TrayUiState())
        private set

    private sealed interface PendingAction {
        data object Discover : PendingAction
        data class Pair(val offer: PairingOffer) : PendingAction
    }

    init {
        refreshSyncStatus()
        scope.launch(Dispatchers.IO) {
            val stored = pairings.state.current()
            publish { it.copy(paired = stored) }
            if (hasLocalNetworkPermission()) {
                withContext(Dispatchers.Main.immediate) {
                    discoverIfAllowed()
                }
            }
        }
    }

    fun refresh() {
        scope.launch(Dispatchers.IO) {
            val stored = pairings.state.current()
            publish { it.copy(paired = stored) }
        }
    }

    /** Called from onResume so returning from Accessibility settings updates the card. */
    fun refreshSyncStatus() {
        state = state.copy(
            clipboardSyncEnabled = TrayAccessibilityService.isEnabled(appContext),
            clipboardSyncPaused = syncPrefs.paused,
        )
    }

    fun setClipboardSyncPaused(paused: Boolean) {
        syncPrefs.paused = paused
        refreshSyncStatus()
    }

    /** Home "Find Mac", also used for the automatic attempt when permission exists. */
    fun discover() {
        if (!hasLocalNetworkPermission()) {
            requestPermission(PendingAction.Discover)
            return
        }
        discoverNow()
    }

    fun discoverIfAllowed() {
        if (hasLocalNetworkPermission() && state.discovery !is DiscoveryUi.Searching) {
            discoverNow()
        }
    }

    private fun discoverNow() {
        discoveryJob?.cancel()
        discovery.stop()
        val macId = state.paired?.macId?.copyOf()
        state = state.copy(discovery = DiscoveryUi.Searching, homeFailure = null)
        discoveryJob = scope.launch(Dispatchers.IO) {
            val result = discovery.discover(macId)
            if (result is DiscoveryResult.Found) {
                result.mac.host.hostAddress?.let { endpoints.write(it, result.mac.port) }
            }
            publish { current ->
                current.copy(
                    discovery = when (result) {
                        is DiscoveryResult.Found -> DiscoveryUi.Found(result.mac.serviceName)
                        DiscoveryResult.NotFound -> DiscoveryUi.NotFound
                    },
                )
            }
        }
    }

    /** Navigates to the pairing screen without starting the scanner yet. */
    fun openPairing() {
        discoveryJob?.cancel()
        discoveryJob = null
        discovery.stop()
        state = state.copy(
            screen = TrayScreen.PAIRING,
            pairing = PairingUi.Idle,
            discovery = DiscoveryUi.Idle,
        )
    }

    /** Called by the activity on a Scan button tap, before the scanner is shown. */
    fun beginScanning() {
        pairingJob?.cancel()
        state = state.copy(screen = TrayScreen.PAIRING, pairing = PairingUi.Scanning)
    }

    fun onScanCancelled() {
        if (state.pairing is PairingUi.Scanning) {
            state = state.copy(pairing = PairingUi.Idle)
        }
    }

    fun onScannerUnavailable() {
        state = state.copy(screen = TrayScreen.PAIRING, pairing = PairingUi.Failed(FailureReason.SCANNER_UNAVAILABLE))
        Log.w(TAG, "pair failed: ${FailureReason.SCANNER_UNAVAILABLE.code}")
    }

    fun onScannerPermissionDenied() {
        state = state.copy(
            screen = TrayScreen.PAIRING,
            pairing = PairingUi.Failed(FailureReason.SCANNER_PERMISSION_DENIED),
        )
        Log.w(TAG, "pair failed: ${FailureReason.SCANNER_PERMISSION_DENIED.code}")
    }

    fun onScannerFailed() {
        state = state.copy(
            screen = TrayScreen.PAIRING,
            pairing = PairingUi.Failed(FailureReason.SCANNER_FAILED),
        )
        Log.w(TAG, "pair failed: ${FailureReason.SCANNER_FAILED.code}")
    }

    /** Raw scanner value. Parsed here; the value itself is never logged. */
    fun onScanned(raw: String) {
        val offer = try {
            PairingUri.parse(raw)
        } catch (e: ProtocolException) {
            state = state.copy(screen = TrayScreen.PAIRING, pairing = PairingUi.Failed(e.reason))
            Log.w(TAG, "pair failed: ${e.reason.code}")
            return
        }
        state = state.copy(screen = TrayScreen.PAIRING, pairing = PairingUi.Looking)
        startPairing(offer)
    }

    private fun startPairing(offer: PairingOffer) {
        if (!hasLocalNetworkPermission()) {
            requestPermission(PendingAction.Pair(offer))
            return
        }
        pairNow(offer)
    }

    private fun pairNow(offer: PairingOffer) {
        pairingJob?.cancel()
        discoveryJob?.cancel()
        state = state.copy(screen = TrayScreen.PAIRING, pairing = PairingUi.Looking)
        pairingJob = scope.launch(Dispatchers.IO) {
            try {
                val found = discovery.discover(offer.macId)
                if (found !is DiscoveryResult.Found) {
                    publishPairing(PairingUi.Failed(FailureReason.MAC_NOT_FOUND))
                    return@launch
                }
                publishPairing(PairingUi.Pairing)
                val result = transport.pair(
                    host = found.mac.host,
                    port = found.mac.port,
                    offer = offer,
                    phoneLabel = phoneLabelBytes,
                )
                ensureActive()
                val failure = pairings.state.completePairing(
                    offer = offer,
                    macLabel = found.mac.serviceName,
                    phoneLabel = phoneLabelText,
                    result = result,
                )
                if (failure == null) {
                    found.mac.host.hostAddress?.let { endpoints.write(it, found.mac.port) }
                    val stored = pairings.state.current()
                    publish {
                        it.copy(
                            paired = stored,
                            pairing = PairingUi.Success(found.mac.serviceName),
                        )
                    }
                } else {
                    val stored = pairings.state.current()
                    publish {
                        it.copy(
                            paired = stored,
                            screen = TrayScreen.PAIRING,
                            pairing = PairingUi.Failed(failure),
                        )
                    }
                    Log.w(TAG, "pair failed: ${failure.code}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                publishPairing(PairingUi.Failed(FailureReason.REJECTED))
                Log.w(TAG, "pair failed: ${FailureReason.REJECTED.code}")
            } finally {
                offer.wipe()
            }
        }
    }

    fun onLocalNetworkPermissionResult(granted: Boolean) {
        val action = pending ?: return
        pending = null
        if (!granted) {
            if (action is PendingAction.Pair) action.offer.wipe()
            when (action) {
                PendingAction.Discover -> {
                    state = state.copy(discovery = DiscoveryUi.Failed(FailureReason.PERMISSION_DENIED))
                }
                is PendingAction.Pair -> {
                    state = state.copy(
                        screen = TrayScreen.PAIRING,
                        pairing = PairingUi.Failed(FailureReason.PERMISSION_DENIED),
                    )
                }
            }
            Log.w(TAG, "failure: ${FailureReason.PERMISSION_DENIED.code}")
            return
        }
        when (action) {
            PendingAction.Discover -> discoverNow()
            is PendingAction.Pair -> pairNow(action.offer)
        }
    }

    fun cancelPairing() {
        pairingJob?.cancel()
        pairingJob = null
        pending?.let { if (it is PendingAction.Pair) it.offer.wipe() }
        pending = null
        discovery.stop()
        state = state.copy(screen = TrayScreen.HOME, pairing = PairingUi.Idle)
    }

    fun finishPairing() {
        state = state.copy(screen = TrayScreen.HOME, pairing = PairingUi.Idle)
        refresh()
        refreshSyncStatus()
        discoverIfAllowed()
    }

    fun unpair() {
        if (state.busy) return
        discoveryJob?.cancel()
        discoveryJob = null
        discovery.stop()
        state = state.copy(busy = true)
        scope.launch(Dispatchers.IO) {
            val deleted = pairings.state.unpair()
            endpoints.clear()
            val stored = pairings.state.current()
            publish {
                it.copy(
                    paired = stored,
                    busy = false,
                    discovery = DiscoveryUi.Idle,
                    pairing = PairingUi.Idle,
                    homeFailure = if (deleted) null else FailureReason.KEY_STORE_FAILED,
                )
            }
            if (!deleted) Log.w(TAG, "failure: ${FailureReason.KEY_STORE_FAILED.code}")
        }
    }

    /** Discovery must stop whenever the screen is left or the app pauses. */
    fun onPause() {
        discoveryJob?.cancel()
        discoveryJob = null
        discovery.stop()
        if (state.discovery is DiscoveryUi.Searching) {
            state = state.copy(discovery = DiscoveryUi.Idle)
        }
        if (state.pairing is PairingUi.Looking || state.pairing is PairingUi.Pairing) {
            pairingJob?.cancel()
            pairingJob = null
            state = state.copy(pairing = PairingUi.Idle)
        }
        // A pending local-network permission request must survive the pause caused
        // by the system permission dialog; it is resolved (and the offer wiped) by
        // onLocalNetworkPermissionResult, or by onDestroy if the activity goes away.
    }

    fun onDestroy() {
        discoveryJob?.cancel()
        pairingJob?.cancel()
        discovery.stop()
        pending?.let { if (it is PendingAction.Pair) it.offer.wipe() }
        pending = null
    }

    private fun requestPermission(action: PendingAction) {
        if (pending != null) return
        pending = action
        try {
            requestLocalNetworkPermission()
        } catch (_: Exception) {
            pending = null
            if (action is PendingAction.Pair) action.offer.wipe()
            state = state.copy(
                discovery = DiscoveryUi.Failed(FailureReason.PERMISSION_DENIED),
                pairing = PairingUi.Failed(FailureReason.PERMISSION_DENIED),
            )
        }
    }

    private suspend fun publishPairing(value: PairingUi) {
        publish { it.copy(screen = TrayScreen.PAIRING, pairing = value) }
    }

    private suspend fun publish(transform: (TrayUiState) -> TrayUiState) {
        withContext(Dispatchers.Main.immediate) {
            state = transform(state)
        }
    }

    private companion object {
        const val TAG = "Tray"
    }
}
