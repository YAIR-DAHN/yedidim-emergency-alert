package il.volunteer.alert

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import il.volunteer.alert.core.UpdateInfo
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Over-the-air updates for an APK shared outside the Play Store.
 *
 * Flow: read update.json from [manifestUrl] -> if versionCode is higher,
 * notify -> on the user's tap, download the APK, check its SHA-256 against
 * update.json, and pass it to Android's installer, which shows its usual
 * "Update this app?" screen. Android only accepts the update if it is signed
 * with the same key as the installed app.
 */
object Updater {

    fun installedVersionCode(ctx: Context): Int =
        @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode

    fun installedVersionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    fun manifestUrl(ctx: Context): String =
        Store.get(ctx).config().updates.manifestUrl.trim().ifEmpty { BuildInfo.DEFAULT_UPDATE_URL }

    /** Blocking. Returns the newer update, or null when up to date. */
    fun check(ctx: Context): UpdateInfo? {
        val url = manifestUrl(ctx)
        require(url.startsWith("https://")) { "לא הוגדרה כתובת עדכונים (https)" }
        val json = httpGet(url).toString(Charsets.UTF_8)
        val info = UpdateInfo.parse(json)
        val store = Store.get(ctx)
        store.lastUpdateCheck = System.currentTimeMillis()
        return if (info.isNewerThan(installedVersionCode(ctx))) {
            store.pendingUpdateJson = UpdateInfo.toJson(info)
            info
        } else {
            store.pendingUpdateJson = null
            null
        }
    }

    fun pending(ctx: Context): UpdateInfo? =
        Store.get(ctx).pendingUpdateJson?.let { runCatching { UpdateInfo.parse(it) }.getOrNull() }
            ?.takeIf { it.isNewerThan(installedVersionCode(ctx)) }

    /** Blocking. Downloads, verifies and starts the install. */
    fun downloadAndInstall(ctx: Context, info: UpdateInfo, progress: (String) -> Unit) {
        progress("מוריד גרסה ${info.versionName}…")
        val file = File(ctx.cacheDir, "update.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        open(info.apkUrl).inputStream.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                    out.write(buf, 0, n)
                }
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (sha != info.sha256) {
            file.delete()
            throw IllegalStateException("הקובץ שהורד לא תואם לחתימה שבקובץ העדכון. העדכון בוטל.")
        }
        progress("פותח את מסך ההתקנה…")
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("update.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) Compat.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, sessionId, Intent(ctx, InstallResultReceiver::class.java), flags)
            session.commit(pi.intentSender)
        } finally {
            session.close()
        }
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "EmergencyAlert-Updater")
        if (c.responseCode !in 200..299) throw IllegalStateException("שגיאת רשת ${c.responseCode}")
        return c
    }

    private fun httpGet(url: String): ByteArray = open(url).inputStream.use { it.readBytes() }
}

/** Receives the installer's answer; opens the system confirm screen when needed. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Log.w("cannot open installer: $it") }
            }
            PackageInstaller.STATUS_SUCCESS -> Log.i("update installed")
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: status.toString()
                Toast.makeText(ctx, "העדכון לא הותקן: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Periodic background check for a new version (only when a manifest URL is set). */
class UpdateJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching { Updater.check(this)?.let { Notifier.showUpdate(this, it) } }
                .onFailure { Log.w("update check failed: $it") }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val JOB_ID = 4711

        /** Never throws: a failure here must not stop the app or the alarm from working. */
        fun schedule(ctx: Context) {
            runCatching { scheduleOrThrow(ctx) }.onFailure { Log.w("update job not scheduled: $it") }
        }

        private fun scheduleOrThrow(ctx: Context) {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!Updater.manifestUrl(ctx).startsWith("https://")) {
                js.cancel(JOB_ID)
                return
            }
            val hours = Store.get(ctx).config().updates.checkEveryHours
            val existing = js.allPendingJobs.firstOrNull { it.id == JOB_ID }
            if (existing != null && existing.intervalMillis == hours * 3_600_000L) return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(ctx, UpdateJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(hours * 3_600_000L)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}
