package com.rohan.calmports.notify

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.rohan.calmports.inbox.ReplyStore
import com.rohan.calmports.inbox.remoteReplyHandle

/**
 * Collects "who messaged" from notifications of [MessageInbox.isCollected] apps. Message text is read
 * only to spot a question, something urgent, or a link; it is never stored or shown. Links are held in
 * memory, and written only if the person drops one into To read. The reply action is held in memory
 * only while the notification is active.
 */
class MessageListener : NotificationListenerService() {
    private val voicemailKeys = HashSet<String>()
    private val conversationKeys = HashMap<String, String>()

    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::take)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = take(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        ReplyStore.removeBySbn(sbn.key)
        if (voicemailKeys.remove(sbn.key)) MessageInbox.setVoicemail(voicemailKeys.isNotEmpty())
        val conversation = conversationKeys.remove(sbn.key) ?: return
        // Opened, or cancelled by the app (read or archived there). Swiping it away keeps it waiting,
        // and so does another notification still showing for the same person (two emails, say).
        val seen = reason == REASON_CLICK || reason == REASON_APP_CANCEL || reason == REASON_APP_CANCEL_ALL
        if (seen && conversation !in conversationKeys.values) MessageInbox.resolve(conversation)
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
        val kind = MessageInbox.kindOf(sbn.packageName)
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val isGroup = style?.isGroupConversation == true || extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val who = MessageSense.chatName(title!!, style?.conversationTitle?.toString(), isGroup)
        val messages = style?.messages.orEmpty()
        // A message with no sender is one you wrote.
        val incoming = messages.filter { it.person != null }
        val latest = if (messages.isEmpty()) text else incoming.lastOrNull()?.text?.toString()
        val stamp = if (n.`when` > 0) n.`when` else sbn.postTime
        MessageInbox.record(
            sbn.packageName, who,
            at = sbn.postTime,
            stamps = if (messages.isEmpty()) listOf(stamp) else incoming.map { it.timestamp },
            isGroup = isGroup,
            signal = MessageSense.signal(latest, kind),
            links = MessageSense.links(latest),
        )
        val key = "${sbn.packageName}|$who"
        if (messages.isNotEmpty() && messages.last().person == null) MessageInbox.answered(key)
        conversationKeys[sbn.key] = key
        remoteReplyHandle(applicationContext, n)?.let { ReplyStore.put(key, sbn.key, it) }
    }
}
