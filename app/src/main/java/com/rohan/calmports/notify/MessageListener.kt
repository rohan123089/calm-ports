package com.rohan.calmports.notify

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.rohan.calmports.agents.AgentWatch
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
        _connected.value = true
        runCatching { sync() }
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        _connected.value = false
        requestRebind(ComponentName(this, MessageListener::class.java))
    }

    /** Rebuilds the mirror from the shade, after connecting or after the list of apps changes. */
    fun reload() = sync()

    /**
     * Reconciles the in-memory mirror with the live notification shade without clearing the UI first.
     * Recovers from any dropped/batched posted or removed callbacks.
     */
    @Synchronized
    fun sync() {
        val current = runCatching { activeNotifications }.getOrNull() ?: return
        val ranking = runCatching { currentRanking }.getOrNull()
        AgentWatch.follow(this)
        current.forEach { AgentWatch.posted(applicationContext, it) }
        AgentWatch.keepOnly(current.mapTo(HashSet()) { it.key })
        val sources = InboxPrefs(this).sources()
        val liveKeys = HashSet<String>(current.size)
        val liveVoicemail = HashSet<String>()
        val nextIncoming = ArrayList<Incoming>(current.size)
        val nextOpens = HashMap<String, PendingIntent>()
        for (sbn in current) {
            val result = parse(sbn, ranking, sources)
            if (result.isVoicemail) liveVoicemail.add(sbn.key)
            val incoming = result.incoming ?: continue
            liveKeys.add(sbn.key)
            nextIncoming.add(incoming)
            result.contentIntent?.let { nextOpens[sbn.key] = it }
            val reply = result.replyHandle
            if (reply != null) ReplyStore.put("${sbn.packageName}|${incoming.who}", sbn.key, reply)
            else ReplyStore.removeBySbn(sbn.key)
        }
        voicemailKeys.clear()
        voicemailKeys.addAll(liveVoicemail)
        MessageInbox.setVoicemail(voicemailKeys.isNotEmpty())
        opens.keys.retainAll(liveKeys)
        opens.putAll(nextOpens)
        ReplyStore.retainBySbn(liveKeys)
        MessageInbox.sync(nextIncoming)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Other apps write these, so an odd one must never bring the launcher down.
        runCatching { AgentWatch.posted(applicationContext, sbn) }
        runCatching { take(sbn) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        AgentWatch.removed(sbn.key)
        synchronized(this) {
            forget(sbn.key)
            if (voicemailKeys.remove(sbn.key)) MessageInbox.setVoicemail(voicemailKeys.isNotEmpty())
        }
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

    @Synchronized
    private fun take(sbn: StatusBarNotification) {
        val result = parse(sbn, runCatching { currentRanking }.getOrNull(), InboxPrefs(this).sources())
        if (result.isVoicemail) {
            voicemailKeys.add(sbn.key)
            MessageInbox.setVoicemail(true)
        } else if (voicemailKeys.remove(sbn.key)) {
            MessageInbox.setVoicemail(voicemailKeys.isNotEmpty())
        }
        val incoming = result.incoming
        if (incoming == null) {
            // An existing notification updated into noise, empty text, ongoing or an unselected source:
            // drop the old copy so it cannot stay stuck in the inbox.
            forget(sbn.key)
            return
        }
        MessageInbox.post(incoming)
        val contentIntent = result.contentIntent
        if (contentIntent != null) opens[sbn.key] = contentIntent else opens.remove(sbn.key)
        val reply = result.replyHandle
        if (reply != null) ReplyStore.put("${sbn.packageName}|${incoming.who}", sbn.key, reply)
        else ReplyStore.removeBySbn(sbn.key)
    }

    private class Parsed(
        val incoming: Incoming? = null,
        val isVoicemail: Boolean = false,
        val contentIntent: PendingIntent? = null,
        val replyHandle: com.rohan.calmports.inbox.ReplyHandle? = null,
    )

    private fun parse(sbn: StatusBarNotification, ranking: RankingMap?, sources: Set<String>): Parsed {
        val n = sbn.notification
        val extras = n.extras ?: return Parsed()
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val isVoicemail = sbn.packageName in MessageInbox.dialerSources && MessageInbox.isVoicemail(title, text)
        if (sbn.packageName !in sources) return Parsed(isVoicemail = isVoicemail)
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0 || n.category in IGNORED) {
            return Parsed(isVoicemail = isVoicemail)
        }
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
            theirs.map { m -> (m.person?.name?.takeIf { group && it.isNotBlank() }?.let { "$it: " } ?: "") + (m.text?.toString() ?: "") }
        } else {
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }
                ?: listOfNotNull(body?.trim()?.takeIf { it.isNotEmpty() })
        }
        if (who.isNullOrBlank() || MessageInbox.isNoise(who, label, text)) return Parsed(isVoicemail = isVoicemail)
        // If the last message is yours, nothing is being asked of you.
        val latest = if (messages.isEmpty()) body else messages.last().takeIf { it.person != null }?.text?.toString()
        // WhatsApp, Signal and Messages update existing notifications in place; prefer the newest message time.
        val latestAt = maxOf(sbn.postTime, theirs.maxOfOrNull { it.timestamp } ?: 0L)

        return Parsed(
            incoming = Incoming(
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                who = who,
                lines = lines,
                count = maxOf(1, theirs.size),
                at = latestAt,
                quiet = isQuiet(sbn.key, ranking),
                group = sbn.groupKey,
                summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                isGroup = group,
                signal = MessageSense.signal(latest, MessageInbox.kindOf(sbn.packageName)),
                links = MessageSense.links(latest),
            ),
            isVoicemail = isVoicemail,
            contentIntent = n.contentIntent,
            replyHandle = remoteReplyHandle(applicationContext, n),
        )
    }

    companion object {
        @Volatile var instance: MessageListener? = null
            private set

        private val _connected = kotlinx.coroutines.flow.MutableStateFlow(false)
        /** Whether Android is telling us about notifications right now. */
        val connected: kotlinx.coroutines.flow.StateFlow<Boolean> = _connected

        private val IGNORED = setOf(Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_TRANSPORT)

        private val opens = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()

        /**
         * Keeps the inbox mirror fresh: syncs immediately if connected, or asks Android to rebind
         * the listener if Notification access is granted but the service was dropped.
         */
        fun syncOrRebind(context: Context) {
            val listener = instance
            if (listener != null) {
                runCatching { listener.sync() }
            } else if (context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)) {
                runCatching { requestRebind(ComponentName(context, MessageListener::class.java)) }
            }
        }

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
            val listener = instance
            sbnKeys.forEach { key ->
                if (listener != null) {
                    runCatching { listener.cancelNotification(key) }
                    listener.forget(key)
                } else {
                    MessageInbox.remove(key)
                    ReplyStore.removeBySbn(key)
                    opens.remove(key)
                }
            }
        }
    }
}
