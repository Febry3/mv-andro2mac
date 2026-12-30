package dev.febry.tray.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.febry.tray.ClipboardPullActivity
import dev.febry.tray.ClipboardSendActivity
import dev.febry.tray.MainActivity
import dev.febry.tray.R
import dev.febry.tray.pairing.AndroidPairingPrefs

/**
 * Home-screen widget with quick two-way clipboard actions: To Mac (sends copied
 * text or image) and From Mac (pulls Mac's latest text or image).
 */
class TrayClipboardWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    private fun updateWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_tray_clipboard)
        val paired = AndroidPairingPrefs(context).read() != null
        val white = 0xFFFFFFFF.toInt()
        val muted = 0xFFA5A5A0.toInt()

        val (state, detail, stateColor) = if (paired) {
            Triple("READY", "Local clipboard · text & images", white)
        } else {
            Triple("SET UP", "Open Tray to pair your Mac", muted)
        }
        views.setTextViewText(R.id.widget_state, state)
        views.setTextColor(R.id.widget_state, stateColor)
        views.setTextViewText(R.id.widget_detail, detail)

        val openHomeIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        val sendTarget = if (paired) {
            Intent(context, ClipboardSendActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        } else {
            openHomeIntent
        }
        val pullTarget = if (paired) {
            Intent(context, ClipboardPullActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        } else {
            openHomeIntent
        }

        val sendPending = PendingIntent.getActivity(
            context,
            10,
            sendTarget,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pullPending = PendingIntent.getActivity(
            context,
            11,
            pullTarget,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val homePending = PendingIntent.getActivity(
            context,
            12,
            openHomeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        views.setOnClickPendingIntent(R.id.widget_root, homePending)
        views.setOnClickPendingIntent(R.id.widget_btn_send, sendPending)
        views.setOnClickPendingIntent(R.id.widget_btn_pull, pullPending)
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val component = ComponentName(context, TrayClipboardWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            val provider = TrayClipboardWidgetProvider()
            for (id in ids) {
                provider.updateWidget(context, manager, id)
            }
        }
    }
}
