package dev.febry.tray

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.febry.tray.ui.HomeScreen
import dev.febry.tray.ui.PairingScreen
import dev.febry.tray.ui.TrayTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: TrayController

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        controller.onLocalNetworkPermissionResult(granted)
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (controller.state.screen == TrayScreen.PAIRING) {
                controller.cancelPairing()
            } else {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = TrayController(
            context = this,
            scope = scope,
            hasLocalNetworkPermission = { LocalNetworkPermission.isGranted(this) },
            requestLocalNetworkPermission = {
                permissionLauncher.launch(LocalNetworkPermission.PERMISSION)
            },
        )
        onBackPressedDispatcher.addCallback(this, backCallback)

        setContent {
            TrayTheme {
                val current = controller.state
                when (current.screen) {
                    TrayScreen.HOME -> HomeScreen(
                        state = current,
                        onFindMac = { controller.discover() },
                        onPair = { controller.openPairing() },
                        onUnpair = { controller.unpair() },
                    )
                    TrayScreen.PAIRING -> PairingScreen(
                        state = current,
                        onScan = { startScanner() },
                        onCancel = { controller.cancelPairing() },
                        onDone = { controller.finishPairing() },
                    )
                }
            }
        }
    }

    private fun startScanner() {
        controller.beginScanning()
        try {
            val scanner = GmsBarcodeScanning.getClient(this)
            scanner.startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue
                    if (raw.isNullOrEmpty()) {
                        controller.onScanCancelled()
                    } else {
                        controller.onScanned(raw)
                    }
                }
                .addOnCanceledListener {
                    controller.onScanCancelled()
                }
                .addOnFailureListener { error ->
                    val mlKitCode = (error as? MlKitException)?.errorCode
                    val apiCode = (error as? ApiException)?.statusCode
                    when {
                        mlKitCode == MlKitException.CODE_SCANNER_CANCELLED ||
                            apiCode == CommonStatusCodes.CANCELED -> controller.onScanCancelled()
                        mlKitCode == MlKitException.CODE_SCANNER_CAMERA_PERMISSION_NOT_GRANTED ->
                            controller.onScannerPermissionDenied()
                        mlKitCode == MlKitException.CODE_SCANNER_UNAVAILABLE ||
                            mlKitCode == MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD ->
                            controller.onScannerUnavailable()
                        else -> controller.onScannerFailed()
                    }
                }
        } catch (_: Exception) {
            controller.onScannerUnavailable()
        }
    }

    override fun onPause() {
        super.onPause()
        controller.onPause()
    }

    override fun onDestroy() {
        controller.onDestroy()
        scope.cancel()
        super.onDestroy()
    }
}
