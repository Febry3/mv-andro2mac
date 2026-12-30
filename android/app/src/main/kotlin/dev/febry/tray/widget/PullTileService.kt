package dev.febry.tray.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.febry.tray.ClipboardPullActivity
import dev.febry.tray.MainActivity
import dev.febry.tray.R
import dev.febry.tray.pairing.AndroidPairingPrefs

/**
 * Quick Settings tile that pulls the latest copied text or image from the paired
 * Mac onto Android's clipboard in one tap.
 */
class PullTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { launch() }
        } else {
            launch()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launch() {
        val paired = AndroidPairingPrefs(this).read() != null
        val intent = if (paired) {
            Intent(this, ClipboardPullActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val paired = AndroidPairingPrefs(this).read() != null
        tile.label = getString(R.string.quick_pull_tile_label)
        tile.subtitle = if (paired) "Copy from Mac" else "Open Tray to pair"
        tile.state = Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tray_tile)
        tile.updateTile()
    }
}
