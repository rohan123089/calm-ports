package com.rohan.calmports.notify

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.rohan.calmports.inbox.ReplyStore
import com.rohan.calmports.inbox.remoteReplyHandle

/**
 * Collects "who messaged" from notifications. It reads only the title (the sender or group) of
 * notifications from [MessageInbox.isCollected] apps. Message text is never stored or shown; the
 * notification's reply action is held in memory only while the notification is active.
 */
class MessageListener : NotificationListenerService() {
    private val voicemailKeys = HashSet<String>()

    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::take)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = take(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        ReplyStore.removeBySbn(sbn.key)
        if (voicemailKeys.remove(sbn.key)) MessageInbox.setVoicemail(voicemailKeys.isNotEmpty())
    }

    private fun take(sbn: StatusBarNotification) {
        val n = sbn.notification
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (sbn.packageName in MessageInbox.dialerSources) {
            if (MessageInbox.isVoicemail(title, text)) {
                voicemailKeys.add(sbn.key)
                MessageInbox.setVoicemail(true)
            }
            return
        }
        if (!MessageInbox.isCollected(sbn.packageName)) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            sbn.packageName
        }
        if (MessageInbox.isNoise(title, label, text)) return
        val who = title!!.trim()
        MessageInbox.record(sbn.packageName, who, sbn.postTime)
        remoteReplyHandle(applicationContext, n)?.let { ReplyStore.put("${sbn.packageName}|$who", sbn.key, it) }
    }
}
