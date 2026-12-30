package dev.febry.tray

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import dev.febry.tray.ui.ConnectedScreen
import dev.febry.tray.ui.PairingScreen
import dev.febry.tray.ui.PermissionsScreen
import dev.febry.tray.ui.QrScannerScreen
import dev.febry.tray.ui.ScannerScreen
import dev.febry.tray.ui.TrayTheme
import dev.febry.tray.widget.TrayClipboardWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: TrayController
    private lateinit var onboardingPrefs: SharedPreferences
    private val scannerOpen = mutableStateOf(false)
    private val showOnboarding = mutableStateOf(false)
    private val permissionRevision = mutableStateOf(0)
    private val cameraAsked = mutableStateOf(false)
    private val localNetworkAsked = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionRevision.value++
        controller.onLocalNetworkPermissionResult(granted)
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionRevision.value++
        if (granted) {
            controller.beginScanning()
            scannerOpen.value = true
        } else {
            controller.onScannerPermissionDenied()
        }
    }

    private val onboardingCameraLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        cameraAsked.value = true
        permissionRevision.value++
    }

    private val onboardingLocalNetworkLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        localNetworkAsked.value = true
        permissionRevision.value++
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
        onboardingPrefs = getSharedPreferences(ONBOARDING_PREFS, MODE_PRIVATE)
        showOnboarding.value = !onboardingPrefs.getBoolean(KEY_ONBOARDING_DONE, false)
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
                if (scannerOpen.value) {
                    QrScannerScreen(
                        onScanned = { raw ->
                            scannerOpen.value = false
                            controller.onScanned(raw)
                        },
                        onCancel = {
                            scannerOpen.value = false
                            controller.onScanCancelled()
                        },
                        onUnavailable = {
                            scannerOpen.value = false
                            controller.onScannerUnavailable()
                        },
                    )
                } else if (showOnboarding.value) {
                    val tick = permissionRevision.value
                    val cameraGranted = remember(tick) {
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                    }
                    val localNetworkGranted = remember(tick) {
                        LocalNetworkPermission.isGranted(this@MainActivity)
                    }
                    PermissionsScreen(
                        cameraGranted = cameraGranted,
                        localNetworkGranted = localNetworkGranted,
                        localNetworkRequired = LocalNetworkPermission.isRequired(),
                        cameraDenied = cameraAsked.value && !cameraGranted,
                        localNetworkDenied = localNetworkAsked.value && !localNetworkGranted,
                        onAllowCamera = {
                            onboardingCameraLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onAllowLocalNetwork = {
                            onboardingLocalNetworkLauncher.launch(LocalNetworkPermission.PERMISSION)
                        },
                        onOpenSettings = { openAppSettings() },
                        onContinue = { finishOnboarding() },
                    )
                } else {
                    val current = controller.state
                    when (current.screen) {
                        TrayScreen.HOME -> {
                            if (current.paired != null) {
                                ConnectedScreen(
                                    state = current,
                                    clipboardState = controller.clipboardState,
                                    pullState = controller.pullState,
                                    onCheck = { controller.discover() },
                                    onPairAnother = { controller.openPairing() },
                                    onUnpair = { controller.unpair() },
                                    onSendClipboard = { controller.sendClipboard() },
                                    onPullFromMac = { controller.pullFromMac() },
                                    onCopyPulledAgain = { controller.copyPulledAgain() },
                                    onSavePulledImage = { controller.savePulledImageToPhotos() },
                                    onSharePulledImage = { uri, mime -> sharePulledImage(uri, mime) },
                                )
                            } else {
                                ScannerScreen(
                                    state = current,
                                    onScan = { startScanner() },
                                    onBack = {},
                                )
                            }
                        }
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
    }

    private fun finishOnboarding() {
        onboardingPrefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        showOnboarding.value = false
        controller.refresh()
        controller.discoverIfAllowed()
    }

    private fun sharePulledImage(uri: Uri, mime: String) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(share, "Share image from Mac"))
    }

    private fun openAppSettings() {
        startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null),
            ),
        )
    }

    private fun startScanner() {
        controller.beginScanning()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            scannerOpen.value = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        controller.onPause()
    }

    override fun onResume() {
        super.onResume()
        permissionRevision.value++
        TrayClipboardWidgetProvider.updateAll(this)
    }

    override fun onDestroy() {
        scannerOpen.value = false
        controller.onDestroy()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ONBOARDING_PREFS = "tray_onboarding_v1"
        private const val KEY_ONBOARDING_DONE = "completed"
    }
}
