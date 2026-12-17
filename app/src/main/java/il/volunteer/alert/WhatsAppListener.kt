package il.volunteer.alert

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import il.volunteer.alert.core.AlertLevel
import il.volunteer.alert.core.IncomingMessage
import il.volunteer.alert.core.Text

/**
 * Reads WhatsApp / WhatsApp Business notifications (only those apps; all
 * others are dropped at once), turns each new chat message into an
 * [IncomingMessage], and lets the shared rule engine decide.
 *
 * Nothing leaves the phone. The group itself can stay silent in WhatsApp;
 * this app makes the noise only for real dispatch calls.
 */
class WhatsAppListener : NotificationListenerService() {

    override fun onListenerConnected() {
        Log.i("listener connected")
        connected = true
        AlarmController.restoreIfPending(this)
        // Catch anything that arrived while we were not connected.
        runCatching { activeNotifications?.forEach { handle(it) } }
    }

    // Overrides NotificationListenerService.onListenerDisconnected (API 24+).
    fun onListenerDisconnected() {
        connected = false
        Log.w("listener disconnected, asking to rebind")
        requestRebind(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        runCatching { handle(sbn) }.onFailure { Log.w("handle failed: $it") }
    }

    internal fun handle(sbn: StatusBarNotification) {
        val store = Store.get(this)
        val config = store.config()
        val watchedApps = config.profiles.filter { it.enabled }.flatMap { it.apps }.toSet()
        if (sbn.packageName !in watchedApps) return

        val messages = MessageExtractor.extract(sbn)
        if (messages.isEmpty()) return
        val now = System.currentTimeMillis()
        val engine = store.engine()
        val triggers = config.profiles.flatMap { p -> p.rules.flatMap { it.anyOf + it.allOf } }.map { Text.normalizeLine(it.value) }

        for (m in messages) {
            val id = "${m.appPackage}|${m.conversationTitle}|${m.timestampMillis}|${m.text.hashCode()}"
            if (!store.markSeen(id)) continue
            val d = engine.evaluate(m, now)
            val mentionsTrigger = triggers.any { it.isNotEmpty() && Text.normalizeLine(m.text).contains(it) }
            if (d.fromMonitoredChat || mentionsTrigger) store.log(d)
            if (d.fromMonitoredChat && m.timestampMillis > store.lastGroupMessageAt) store.lastGroupMessageAt = m.timestampMillis
            if (d.level == AlertLevel.CRITICAL) QuickReply.capture(sbn, m.conversationTitle)
            else QuickReply.refreshIfSameChat(sbn, m.conversationTitle)
            when (d.level) {
                AlertLevel.CRITICAL -> AlarmController.raise(this, d, sbn.notification.contentIntent)
                AlertLevel.NORMAL -> Notifier.showNormal(this, d, sbn.notification.contentIntent)
                AlertLevel.IGNORE -> {}
            }
            if (d.level != AlertLevel.IGNORE) store.persistDuplicates()
        }
    }

    companion object {
        @Volatile var connected = false

        fun isEnabled(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(ctx, WhatsAppListener::class.java)
            return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        fun requestRebind(ctx: Context) {
            // Static NotificationListenerService.requestRebind (API 24), via reflection.
            runCatching {
                NotificationListenerService::class.java.getMethod("requestRebind", ComponentName::class.java)
                    .invoke(null, ComponentName(ctx, WhatsAppListener::class.java))
            }
        }
    }
}

/** Turns a WhatsApp notification into chat messages. */
object MessageExtractor {

    private const val FLAG_GROUP_SUMMARY = 0x00000200

    fun extract(sbn: StatusBarNotification): List<IncomingMessage> {
        val n = sbn.notification
        if (n.flags and FLAG_GROUP_SUMMARY != 0) return emptyList()       // "5 messages from 2 chats"
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return emptyList() // "WhatsApp Web is active", calls
        val ex: Bundle = n.extras ?: return emptyList()

        val title = ex.getCharSequence("android.title")?.toString()
        val convTitle = ex.getCharSequence("android.conversationTitle")?.toString()
        val groupFlag: Boolean? = if (ex.containsKey("android.isGroupConversation")) ex.getBoolean("android.isGroupConversation") else null
        val selfName = ex.getCharSequence("android.selfDisplayName")?.toString()
            ?: Compat.personName(ex.get("android.messagingUser"))

        val raw = ex.getParcelableArray("android.messages")
        if (raw != null && raw.isNotEmpty()) {
            val isGroup = groupFlag ?: (convTitle != null)
            val chat = convTitle ?: title
            return raw.mapNotNull { it as? Bundle }.mapNotNull { b ->
                val text = b.getCharSequence("text")?.toString() ?: return@mapNotNull null
                val sender = b.getCharSequence("sender")?.toString() ?: Compat.personName(b.get("sender_person"))
                IncomingMessage(
                    appPackage = sbn.packageName,
                    conversationTitle = chat,
                    isGroup = isGroup,
                    sender = sender,
                    isFromSelf = sender == null || (selfName != null && sender == selfName),
                    text = text,
                    timestampMillis = b.getLong("time", sbn.postTime),
                )
            }
        }

        // Older layout: title "Group: Sender" or "Group (2 messages): Sender", text = message.
        val text = (ex.getCharSequence("android.bigText") ?: ex.getCharSequence("android.text"))?.toString() ?: return emptyList()
        var chat = convTitle ?: title
        var sender: String? = null
        var isGroup = groupFlag ?: (convTitle != null)
        if (convTitle == null && title != null && title.contains(": ")) {
            chat = title.substringBefore(": ")
            sender = title.substringAfter(": ")
            isGroup = true
        }
        return listOf(
            IncomingMessage(sbn.packageName, chat, isGroup, sender, false, text, n.`when`.takeIf { it > 0 } ?: sbn.postTime)
        )
    }
}

/** The WhatsApp chat link from the latest alert, used by "open in WhatsApp". */
object ChatLinks {
    @Volatile var lastChatIntent: PendingIntent? = null
}
