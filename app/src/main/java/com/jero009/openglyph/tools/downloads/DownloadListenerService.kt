package com.jero009.openglyph.tools.downloads

import android.app.Notification
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.status.TriggerService

/** Shows download progress from other apps' notifications on the Glyph. Must be granted listener access in system settings. */
class DownloadListenerService : NotificationListenerService() {
    private val progress = HashMap<String, Int>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!Settings.toolEnabled(this, "downloads")) return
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
        val key = sbn?.key ?: return
        if (progress.containsKey(key)) complete(key)
    }

    private fun complete(key: String) {
        if (progress.remove(key) != null) {
            AppMode.hold("download:$key", null)
            AppMode.flash(downloadDoneFrame(), 2000)
            TriggerService.update(this)
        }
    }
}
