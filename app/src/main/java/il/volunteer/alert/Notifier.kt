package il.volunteer.alert

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import il.volunteer.alert.core.Decision
import il.volunteer.alert.core.UpdateInfo

/** Builds and posts this app's notifications. */
object Notifier {

    const val CH_CRITICAL = "critical_v1"
    const val CH_NORMAL = "normal_v1"
    const val CH_UPDATES = "updates_v1"

    // NotificationManager.IMPORTANCE_* (API 24+ constants)
    private const val IMPORTANCE_HIGH = 4
    private const val IMPORTANCE_DEFAULT = 3

    private const val ID_CRITICAL = 1001
    private const val ID_UPDATE = 1002

    fun ensureChannels(ctx: Context) {
        val nm = nm(ctx)
        // The alarm sound is played by AlarmController on the alarm channel,
        // so this channel itself is silent (no double sound).
        Compat.createChannel(
            nm, CH_CRITICAL, "קריאות חירום (אזעקה)",
            "קריאת מוקד מהקבוצה. מופיעה על מסך הנעילה עם צליל אזעקה.",
            IMPORTANCE_HIGH, null, null, vibrate = false, bypassDnd = true,
        )
        Compat.createChannel(
            nm, CH_NORMAL, "קריאות חוזרות ועדכונים",
            "התראה רגילה, לפי מצב הצליל של הטלפון.",
            IMPORTANCE_HIGH,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
            vibrate = true, bypassDnd = false,
        )
        Compat.createChannel(
            nm, CH_UPDATES, "עדכוני גרסה", "כשיש גרסה חדשה של האפליקציה.",
            IMPORTANCE_DEFAULT, null, null, vibrate = false, bypassDnd = false,
        )
    }

    fun showCritical(ctx: Context, d: Decision, ringing: Boolean) {
        ensureChannels(ctx)
        val a = d.alert
        val title = "🚨 " + (a?.header ?: "קריאת חירום")
        val line = listOfNotNull(a?.addressLine, a?.eventType).joinToString(" · ").ifEmpty { d.message.text.take(120) }
        val big = buildString {
            if (a != null) a.bodyLines.forEach { appendLine(it) } else appendLine(d.message.text)
            append("נשלח ע\"י ${d.message.sender ?: "?"} · ${d.message.conversationTitle ?: ""}")
        }
        val settings = Store.get(ctx).config().alarm

        @Suppress("DEPRECATION")
        val b = Notification.Builder(ctx)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(Notification.BigTextStyle().bigText(big))
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFD32F2F.toInt())
            .setWhen(d.message.timestampMillis)
            .setShowWhen(true)
            .setOngoing(ringing)
            .setAutoCancel(!ringing)
            .setOnlyAlertOnce(!ringing)
            .setContentIntent(AlertActivity.pending(ctx, AlertActivity.ACTION_SHOW, 1))
        Compat.setChannel(b, CH_CRITICAL)
        if (ringing && settings.fullScreen) {
            b.setFullScreenIntent(AlertActivity.pending(ctx, AlertActivity.ACTION_FULLSCREEN, 2), true)
        }
        @Suppress("DEPRECATION")
        run {
            if (ringing) b.addAction(0, "השתק", ActionReceiver.pending(ctx, ActionReceiver.ACTION_STOP))
            if (a?.navigationQuery != null) b.addAction(0, "ניווט", AlertActivity.pending(ctx, AlertActivity.ACTION_NAVIGATE, 3))
            b.addAction(0, "פתח בוואטסאפ", AlertActivity.pending(ctx, AlertActivity.ACTION_OPEN_CHAT, 4))
        }
        nm(ctx).notify(ID_CRITICAL, b.build())
    }

    fun showNormal(ctx: Context, d: Decision, chatIntent: PendingIntent?) {
        ensureChannels(ctx)
        val lines = d.message.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val title = d.alert?.header ?: (d.ruleName ?: "הודעה מהקבוצה")
        @Suppress("DEPRECATION")
        val b = Notification.Builder(ctx)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle("$title · ${d.message.conversationTitle ?: ""}")
            .setContentText(lines.joinToString(" · ").take(200))
            .setStyle(Notification.BigTextStyle().bigText(lines.joinToString("\n") + "\n(${d.reason})"))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setPriority(Notification.PRIORITY_HIGH)
            .setColor(0xFFD32F2F.toInt())
            .setWhen(d.message.timestampMillis)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(chatIntent ?: MainActivity.pending(ctx))
        Compat.setChannel(b, CH_NORMAL)
        nm(ctx).notify((d.message.timestampMillis / 1000 % 100_000).toInt() + 2000, b.build())
    }

    fun showUpdate(ctx: Context, u: UpdateInfo) {
        ensureChannels(ctx)
        @Suppress("DEPRECATION")
        val b = Notification.Builder(ctx)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle("גרסה חדשה זמינה: ${u.versionName}")
            .setContentText(u.notes.ifEmpty { "הקש כדי לעדכן" })
            .setStyle(Notification.BigTextStyle().bigText(u.notes.ifEmpty { "הקש כדי לעדכן" }))
            .setAutoCancel(true)
            .setContentIntent(MainActivity.pending(ctx, openUpdates = true))
        Compat.setChannel(b, CH_UPDATES)
        nm(ctx).notify(ID_UPDATE, b.build())
    }

    fun cancelCritical(ctx: Context) = nm(ctx).cancel(ID_CRITICAL)

    private fun nm(ctx: Context) = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
}

/** Handles "השתק" from the notification. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ACTION_STOP) AlarmController.stop(ctx)
    }

    companion object {
        const val ACTION_STOP = "il.volunteer.alert.STOP"
        fun pending(ctx: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                ctx, action.hashCode(),
                Intent(ctx, ActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or Compat.FLAG_IMMUTABLE,
            )
    }
}

/** After a reboot or an app update: put back sound settings and re-arm update checks. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AlarmController.restoreIfPending(ctx)
        UpdateJobService.schedule(ctx)
        WhatsAppListener.requestRebind(ctx)
    }
}
