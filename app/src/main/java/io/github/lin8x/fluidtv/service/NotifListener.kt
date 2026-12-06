package io.github.lin8x.fluidtv.service

import android.app.Notification
import android.content.ComponentName
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.lin8x.fluidtv.feature.Live
import io.github.lin8x.fluidtv.feature.Note

/** Notification access: shows your apps' notifications in FluidTV, and feeds Now playing. */
class NotifListener : NotificationListenerService() {
    private var sessions: MediaSessionManager? = null
    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { cs -> live?.mediaChanged(cs.orEmpty()) }

    override fun onListenerConnected() {
        instance = this
        resync()
        runCatching {
            sessions = getSystemService(MediaSessionManager::class.java)
            val cn = ComponentName(this, NotifListener::class.java)
            sessions?.addOnActiveSessionsChangedListener(onSessions, cn)
            live?.mediaChanged(sessions?.getActiveSessions(cn).orEmpty())
        }
    }

    override fun onListenerDisconnected() {
        runCatching { sessions?.removeOnActiveSessionsChangedListener(onSessions) }
        if (instance === this) instance = null
    }

    fun resync() {
        val l = live ?: return
        runCatching { activeNotifications }.getOrNull()?.sortedByDescending { it.postTime }?.forEach { sbn -> toNote(sbn)?.let { l.posted(it, false) } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) { toNote(sbn)?.let { live?.posted(it, true) } }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { live?.removed(sbn.key) }

    private fun toNote(s: StatusBarNotification): Note? {
        val n = s.notification
        if (s.packageName == packageName || !s.isClearable || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return null
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.packageName, 0)).toString() }.getOrDefault(s.packageName)
        return Note(s.key, s.packageName, app, title, text, s.postTime, (n.color.toLong() and 0xFFFFFFFFL).takeIf { it != 0L } ?: 0xFF2F8FD8,
            n.contentIntent, n.smallIcon)
    }

    fun dismiss(key: String) = runCatching { cancelNotification(key) }
    fun dismissAll() = runCatching { cancelAllNotifications() }

    companion object {
        @Volatile var instance: NotifListener? = null
        @Volatile var live: Live? = null
    }
}
