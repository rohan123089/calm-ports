package com.rohan.calmports.notify

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.rohan.calmports.inbox.InboxPrefs
import com.rohan.calmports.inbox.ReplyStore
import com.rohan.calmports.inbox.remoteReplyHandle

/**
 * Mirrors the notifications of the apps the inbox follows. Sender, message text and links are held in memory
 * only, for as long as the notification is showing. It never blocks or hides anything in the shade; it dismisses
 * a notification only when you press Clear.
 */
class MessageListener : NotificationListenerService() {
    private val voicemailKeys = HashSet<String>()

    override fun onListenerConnected() {
        instance = this
        reload()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        requestRebind(ComponentName(this, MessageListener::class.java))
    }

    /** Rebuilds the mirror from the shade, after connecting or after the list of apps changes. */
    fun reload() {
        MessageInbox.clearAll()
        ReplyStore.clearAll()
        opens.clear()
        voicemailKeys.clear()
        MessageInbox.setVoicemail(false)
        runCatching { activeNotifications }.getOrNull()?.forEach(::take)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = take(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        forget(sbn.key)
        if (voicemailKeys.remove(sbn.key)) MessageInbox.setVoicemail(voicemailKeys.isNotEmpty())
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) {
        MessageInbox.setQuiet(rankingMap.orderedKeys.associateWith { isQuiet(it, rankingMap) })
    }

    private fun forget(sbnKey: String) {
        MessageInbox.remove(sbnKey)
        ReplyStore.removeBySbn(sbnKey)
        opens.remove(sbnKey)
    }

    private fun isQuiet(key: String, map: RankingMap?): Boolean {
        val ranking = Ranking()
        if (map == null || !map.getRanking(key, ranking)) return false
        return ranking.importance < NotificationManager.IMPORTANCE_DEFAULT || !ranking.matchesInterruptionFilter()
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
        }
        if (sbn.packageName !in InboxPrefs(this).sources()) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0 || n.category in IGNORED) return
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            sbn.packageName
        }

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val messages = style?.messages.orEmpty()
        // Your own replies sit in the same notification with no sender; they are not incoming.
        val theirs = messages.filter { it.person != null }
        val group = style?.isGroupConversation == true || extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val who = title?.let { MessageSense.chatName(it, style?.conversationTitle?.toString(), group) }
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: text
        val lines = if (theirs.isNotEmpty()) {
            theirs.map { m -> (if (group) "${m.person?.name}: " else "") + (m.text?.toString() ?: "") }
        } else {
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }
                ?: listOfNotNull(body?.trim()?.takeIf { it.isNotEmpty() })
        }
        if (MessageInbox.isNoise(who, label, text)) return
        // If the last message is yours, nothing is being asked of you.
        val latest = if (messages.isEmpty()) body else messages.last().takeIf { it.person != null }?.text?.toString()

        MessageInbox.post(
            Incoming(
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                who = who!!,
                lines = lines,
                count = maxOf(1, theirs.size),
                at = sbn.postTime,
                quiet = isQuiet(sbn.key, currentRanking),
                group = sbn.groupKey,
                summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                isGroup = group,
                signal = MessageSense.signal(latest, MessageInbox.kindOf(sbn.packageName)),
                links = MessageSense.links(latest),
            ),
        )
        n.contentIntent?.let { opens[sbn.key] = it }
        remoteReplyHandle(applicationContext, n)?.let { ReplyStore.put("${sbn.packageName}|$who", sbn.key, it) }
    }

    companion object {
        @Volatile var instance: MessageListener? = null
            private set

        private val IGNORED = setOf(Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_TRANSPORT)

        private val opens = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()

        /** Opens the exact chat or mail behind one of these notifications. False if none can. */
        fun open(sbnKeys: Collection<String>): Boolean {
            for (key in sbnKeys.reversed()) {
                val intent = opens[key] ?: continue
                val options = ActivityOptions.makeBasic()
                if (Build.VERSION.SDK_INT >= 34) {
                    options.pendingIntentBackgroundActivityStartMode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
                val sent = runCatching { intent.send(null, 0, null, null, null, null, options.toBundle()) }.isSuccess
                if (sent) return true
            }
            return false
        }

        fun dismiss(sbnKeys: Collection<String>) {
            val listener = instance ?: return
            sbnKeys.forEach { key ->
                runCatching { listener.cancelNotification(key) }
                listener.forget(key)
            }
        }
    }
}
