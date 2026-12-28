package com.jero009.openglyph.tools.downloads

import android.app.Notification
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jero009.openglyph.alerts.Alerts
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.status.TriggerService

/** Shows download progress from other apps' notifications on the Glyph. Must be granted listener access in system settings. */
class DownloadListenerService : NotificationListenerService() {
    private val progress = HashMap<String, Int>()
    private val main = Handler(Looper.getMainLooper())

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        Alerts.onPosted(sbn)
        if (!Settings.toolEnabled(this, "downloads")) { clearHolds(); return }
        val key = sbn?.key ?: return
        val extras: Bundle = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val map = HashMap<String, Any?>()
        for (k in extras.keySet()) map[k] = extras.get(k)
        val pct = parseProgress(map, title, text) ?: return
        if (pct >= 100) complete(key) else {
            progress[key] = pct
            val id = "download:$key"
            AppMode.hold(id, null) // re-register so the newest updated download wins
            AppMode.hold(id) { progress[key]?.let { downloadFrame(Settings.downloadStyle(this), it) } }
            TriggerService.update(this)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        Alerts.onRemoved(sbn)
        val key = sbn?.key ?: return
        if (progress.containsKey(key)) complete(key)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Alerts.clearAll()
        clearHolds()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Removes every tracked download hold (tool disabled mid-download or listener disconnected). */
    private fun clearHolds() {
        if (progress.isEmpty()) return
        for (key in progress.keys.toList()) AppMode.hold("download:$key", null)
        progress.clear()
        TriggerService.update(this)
    }

    private fun complete(key: String) {
        if (progress.remove(key) != null) {
            AppMode.hold("download:$key", null)
            if (!Settings.toolEnabled(this, "downloads")) return
            AppMode.flash(downloadDoneFrame(), FLASH_MS)
            // Decide start/stop only after the flash has had its window: an immediate update()
            // would stop TriggerService and AppMode.clear() would wipe the flash before it renders.
            main.postDelayed({ TriggerService.update(this) }, FLASH_MS)
        }
    }

    companion object {
        const val FLASH_MS = 2000L
    }
}
