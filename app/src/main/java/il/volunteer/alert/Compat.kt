package il.volunteer.alert

import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager

/**
 * Calls to Android APIs newer than the compile SDK, made through reflection.
 * Each one degrades quietly on phones that lack the API. (In an Android
 * Studio build with a recent compile SDK these could be direct calls; they
 * are kept this way so both build paths share one source.)
 */
object Compat {

    const val FLAG_IMMUTABLE = 0x04000000
    const val FLAG_MUTABLE = 0x02000000

    private fun method(target: Any, name: String, vararg types: Class<*>?) =
        runCatching { target.javaClass.getMethod(name, *types) }.getOrNull()

    fun createChannel(
        nm: NotificationManager,
        id: String,
        name: String,
        description: String,
        importance: Int,
        sound: Uri?,
        soundAttrs: AudioAttributes?,
        vibrate: Boolean,
        bypassDnd: Boolean,
    ) {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            val cls = Class.forName("android.app.NotificationChannel")
            val ch = cls.getConstructor(String::class.java, CharSequence::class.java, Int::class.javaPrimitiveType)
                .newInstance(id, name, importance)
            cls.getMethod("setDescription", String::class.java).invoke(ch, description)
            cls.getMethod("setSound", Uri::class.java, AudioAttributes::class.java).invoke(ch, sound, soundAttrs)
            cls.getMethod("enableVibration", Boolean::class.javaPrimitiveType).invoke(ch, vibrate)
            cls.getMethod("setBypassDnd", Boolean::class.javaPrimitiveType).invoke(ch, bypassDnd)
            cls.getMethod("setLockscreenVisibility", Int::class.javaPrimitiveType).invoke(ch, Notification.VISIBILITY_PUBLIC)
            cls.getMethod("enableLights", Boolean::class.javaPrimitiveType).invoke(ch, true)
            cls.getMethod("setLightColor", Int::class.javaPrimitiveType).invoke(ch, 0xFFFF0000.toInt())
            nm.javaClass.getMethod("createNotificationChannel", cls).invoke(nm, ch)
        } catch (t: Throwable) {
            Log.w("channel $id: $t")
        }
    }

    fun setChannel(b: Notification.Builder, channelId: String) {
        method(b, "setChannelId", String::class.java)?.invoke(b, channelId)
    }

    /** Android 14+: has the user allowed full-screen alerts for this app? */
    fun canUseFullScreenIntent(nm: NotificationManager): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return (method(nm, "canUseFullScreenIntent")?.invoke(nm) as? Boolean) ?: true
    }

    fun canRequestPackageInstalls(pm: PackageManager): Boolean {
        if (Build.VERSION.SDK_INT < 26) return true
        return (method(pm, "canRequestPackageInstalls")?.invoke(pm) as? Boolean) ?: false
    }

    fun showOverLockScreen(a: Activity) {
        if (Build.VERSION.SDK_INT >= 27) {
            method(a, "setShowWhenLocked", Boolean::class.javaPrimitiveType)?.invoke(a, true)
            method(a, "setTurnScreenOn", Boolean::class.javaPrimitiveType)?.invoke(a, true)
        }
        @Suppress("DEPRECATION")
        a.window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
    }

    /** android.app.Person#getName, for MessagingStyle senders (API 28+). */
    fun personName(person: Any?): String? =
        person?.let { method(it, "getName")?.invoke(it) as? CharSequence }?.toString()

    /**
     * Options for PendingIntent.send() that let another app's PendingIntent
     * open its screen (Android 14+ asks the sender to opt in).
     */
    fun allowBackgroundStartOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < 34) return null
        return try {
            val cls = Class.forName("android.app.ActivityOptions")
            val opts = cls.getMethod("makeBasic").invoke(null)
            cls.getMethod("setPendingIntentBackgroundActivityStartMode", Int::class.javaPrimitiveType).invoke(opts, 1)
            cls.getMethod("toBundle").invoke(opts) as Bundle
        } catch (t: Throwable) {
            null
        }
    }
}
