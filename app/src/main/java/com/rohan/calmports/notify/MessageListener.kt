package com.rohan.calmports.notify

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Collects "who messaged" from notifications. It reads only the title (the sender or group) of
 * notifications from [MessageInbox.sources]; the message text is never stored or shown.
 */
class MessageListener : NotificationListenerService() {
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::take)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = take(sbn)

    private fun take(sbn: StatusBarNotification) {
        if (sbn.packageName !in MessageInbox.sources) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            sbn.packageName
        }
        if (MessageInbox.isNoise(title, label, text)) return
        MessageInbox.record(sbn.packageName, title!!.trim(), sbn.postTime)
    }
}
