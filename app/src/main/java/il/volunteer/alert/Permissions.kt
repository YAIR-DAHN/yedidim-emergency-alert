package il.volunteer.alert

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** One setting the app needs, with a check and a way to open it. */
data class PermissionItem(
    val title: String,
    val why: String,
    val required: Boolean,
    val granted: (Context) -> Boolean,
    val open: (Activity) -> Unit,
)

object Permissions {

    private fun nm(ctx: Context) = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun Activity.tryStart(vararg intents: Intent) {
        for (i in intents) if (runCatching { startActivity(i) }.isSuccess) return
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    val items: List<PermissionItem> = listOf(
        PermissionItem(
            "גישה להתראות",
            "כדי לקרוא את ההתראות של וואטסאפ ולזהות קריאת מוקד. בלי זה האפליקציה לא עובדת.",
            required = true,
            granted = { WhatsAppListener.isEnabled(it) },
            open = { a ->
                val cn = ComponentName(a, WhatsAppListener::class.java).flattenToString()
                a.tryStart(
                    Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS")
                        .putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", cn),
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                )
            },
        ),
        PermissionItem(
            "הצגת התראות",
            "כדי להציג את הקריאה על המסך ועל מסך הנעילה.",
            required = true,
            granted = { Build.VERSION.SDK_INT < 33 || it.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED },
            open = { a ->
                if (Build.VERSION.SDK_INT >= 33) a.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
                else a.tryStart(Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", a.packageName))
            },
        ),
        PermissionItem(
            "גישה ל'נא לא להפריע'",
            "כדי לצלצל גם כשהטלפון במצב נא לא להפריע, ולהחזיר את המצב הקודם אחרי הקריאה.",
            required = true,
            granted = { nm(it).isNotificationPolicyAccessGranted },
            open = { a -> a.tryStart(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
        ),
        PermissionItem(
            "התראות במסך מלא",
            "כדי שהקריאה תקפוץ על כל המסך גם כשהטלפון נעול (אנדרואיד 14 ומעלה).",
            required = false,
            granted = { Compat.canUseFullScreenIntent(nm(it)) },
            open = { a ->
                a.tryStart(Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", Uri.parse("package:${a.packageName}")))
            },
        ),
        PermissionItem(
            "ללא הגבלת סוללה",
            "כדי שהמערכת לא תרדים את האפליקציה. בסמסונג כדאי גם להוסיף ל'אפליקציות שלא נכנסות למצב שינה'.",
            required = false,
            granted = { (it.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(it.packageName) },
            open = { a ->
                @Suppress("BatteryLife")
                a.tryStart(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}")),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                )
            },
        ),
    )

    fun allRequiredGranted(ctx: Context) = items.filter { it.required }.all { it.granted(ctx) }

    fun openInstallUnknownApps(a: Activity) {
        a.tryStart(Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:${a.packageName}")))
    }

    fun openAppDetails(a: Activity) {
        a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
    }
}
