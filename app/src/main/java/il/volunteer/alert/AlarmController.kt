package il.volunteer.alert

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Vibrator
import il.volunteer.alert.core.AlarmSettings
import il.volunteer.alert.core.AlertLevel
import il.volunteer.alert.core.AlertParser
import il.volunteer.alert.core.Apps
import il.volunteer.alert.core.Decision
import il.volunteer.alert.core.Defaults
import il.volunteer.alert.core.IncomingMessage
import il.volunteer.alert.core.NightHours
import il.volunteer.alert.core.Sounds

/**
 * The loud part. On a CRITICAL decision it:
 *  1. remembers the current do-not-disturb mode and alarm volume,
 *  2. lets alarms through do-not-disturb (needs "Do Not Disturb access"),
 *  3. plays the alarm sound on the alarm channel, which rings in silent mode,
 *  4. vibrates and flashes the torch,
 *  5. after the set time, or when stopped, puts everything back as it was.
 *
 * The saved state is written to storage first, so even if the app is killed
 * mid-alarm, the phone is restored the next time the app runs.
 */
object AlarmController {

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var torchId: String? = null
    private var torchOn = false
    private var appCtx: Context? = null

    /** The alert on screen / ringing now. */
    @Volatile var current: Decision? = null
        private set
    @Volatile var ringing = false
        private set

    /** Called on the main thread whenever ringing starts or stops. */
    var onStateChanged: (() -> Unit)? = null

    private val autoStop = Runnable { appCtx?.let { stop(it) } }

    fun raise(ctx: Context, d: Decision, chatIntent: PendingIntent?) {
        handler.post {
            val app = ctx.applicationContext
            appCtx = app
            current = d
            ChatLinks.lastChatIntent = chatIntent
            val store = Store.get(app)
            val now = System.currentTimeMillis()
            val s = NightHours.effective(store.config().alarm, now, store.localOffset(now))
            startRinging(app, s)
            Notifier.showCritical(app, d, ringing = true)
            onStateChanged?.invoke()
        }
    }

    /** A test alarm with a sample call, from the settings screen. */
    fun test(ctx: Context) {
        val text = "🚨מוקד חירום דן🚨\nבני ברק הרצל 12\nבדיקה - זו התראת ניסיון"
        val msg = IncomingMessage(Apps.WHATSAPP, "התראת ניסיון", true, "בדיקה", false, text, System.currentTimeMillis())
        val d = Decision(
            level = AlertLevel.CRITICAL, message = msg, reason = "התראת ניסיון",
            alert = AlertParser.parse(text, listOf(Defaults.TRIGGER)), fromMonitoredChat = true,
        )
        raise(ctx, d, null)
    }

    fun stop(ctx: Context) {
        handler.post {
            val app = ctx.applicationContext
            handler.removeCallbacks(autoStop)
            if (ringing) {
                silence(app)
                current?.let { Notifier.showCritical(app, it, ringing = false) }
            }
            onStateChanged?.invoke()
        }
    }

    private fun silence(app: Context) {
        ringing = false
        stopSound(); stopVibrate(app); stopTorch(app)
        restore(app)
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    /** Restores sound settings left over from an alarm that was cut short. */
    fun restoreIfPending(ctx: Context) {
        handler.post { if (!ringing) restore(ctx.applicationContext) }
    }

    // ------------------------------------------------------------------

    private fun startRinging(ctx: Context, s: AlarmSettings) {
        val plays = Sounds.plays(s)
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, s.durationSeconds * 1000L)
        if (ringing) {
            if (plays == 0) return // continuous and already ringing: just extend
            silence(ctx) // short sound: play it again for the new call
        }
        ringing = true

        stopPreview(ctx)
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "emergencyalert:alarm").apply {
            setReferenceCounted(false)
            acquire(s.durationSeconds * 1000L + 10_000L)
        }

        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val filter = nm.currentInterruptionFilter
        val quietNow = am.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        val playSound = s.overrideSilent || !quietNow

        if (playSound) {
            val state = linkedMapOf<String, Any?>(
                "alarmVolume" to am.getStreamVolume(AudioManager.STREAM_ALARM),
                "filter" to filter,
                "filterChanged" to false,
            )
            if (s.overrideSilent && nm.isNotificationPolicyAccessGranted &&
                (filter == NotificationManager.INTERRUPTION_FILTER_NONE || filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            ) {
                runCatching {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
                    state["filterChanged"] = true
                }.onFailure { Log.w("dnd change failed: $it") }
            }
            Store.get(ctx).saveRestoreState(state)
            runCatching {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, maxOf(1, max * s.volumePercent / 100), 0)
            }.onFailure { Log.w("volume change failed: $it") }
            startSound(ctx, s.sound, plays)
        } else if (plays > 0) {
            // Short alert while the phone is quiet and override is off: flash/vibrate briefly.
            handler.removeCallbacks(autoStop)
            handler.postDelayed(autoStop, 3000L)
        }
        if (s.vibrate) startVibrate(ctx, plays)
        if (s.flashTorch) startTorch(ctx)
    }

    private fun restore(ctx: Context) {
        val st = Store.get(ctx).restoreState() ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, (st["alarmVolume"] as Number).toInt(), 0) }
        if (st["filterChanged"] == true && nm.isNotificationPolicyAccessGranted) {
            runCatching { nm.setInterruptionFilter((st["filter"] as Number).toInt()) }
        }
        Store.get(ctx).saveRestoreState(null)
        Log.i("sound settings restored")
    }

    private fun rawId(sound: String): Int = when (sound) {
        Sounds.DOUBLE -> R.raw.double_beep
        Sounds.TRIPLE -> R.raw.triple_beep
        Sounds.PAGER -> R.raw.pager
        Sounds.CHIME -> R.raw.chime
        Sounds.BEEPS -> R.raw.beeps
        Sounds.SIREN -> R.raw.siren
        else -> R.raw.double_beep
    }

    fun soundUri(ctx: Context, sound: String): Uri = when {
        sound == Sounds.SYSTEM_ALARM -> RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        sound.startsWith("content://") || sound.startsWith("android.resource://") -> Uri.parse(sound)
        else -> Uri.parse("android.resource://${ctx.packageName}/${rawId(sound)}")
    }

    private val alarmAttrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * plays = 0: loop until stopped. plays > 0: play that many times with a
     * short gap, then end the alarm (screen and notification stay).
     */
    private fun startSound(ctx: Context, sound: String, plays: Int) {
        stopSound()
        var played = 0
        fun tryPlay(uri: Uri): Boolean = runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(alarmAttrs)
                setDataSource(ctx, uri)
                isLooping = plays == 0
                if (plays > 0) setOnCompletionListener { mp ->
                    played++
                    if (played < plays) handler.postDelayed({ if (player === mp) runCatching { mp.seekTo(0); mp.start() } }, 350L)
                    else { handler.removeCallbacks(autoStop); handler.postDelayed(autoStop, 1200L) }
                }
                prepare()
                start()
            }
        }.isSuccess
        if (!tryPlay(soundUri(ctx, sound))) {
            Log.w("sound $sound failed, using built-in sound")
            tryPlay(soundUri(ctx, if (plays == 0) Sounds.SIREN else Sounds.DOUBLE))
        }
    }

    // ---- preview from the settings screen (no do-not-disturb change) ----

    private var previewPlayer: MediaPlayer? = null
    private var previewRestoreVolume = -1
    private val endPreview = Runnable { stopPreview(appCtx) }

    fun preview(ctx: Context, sound: String, volumePercent: Int) {
        handler.post {
            if (ringing) return@post
            val app = ctx.applicationContext
            appCtx = app
            stopPreview(app)
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            previewRestoreVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            runCatching {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, maxOf(1, max * volumePercent / 100), 0)
            }
            runCatching {
                previewPlayer = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    setDataSource(app, soundUri(app, sound))
                    setOnCompletionListener { handler.post(endPreview) }
                    prepare()
                    start()
                }
            }.onFailure { Log.w("preview failed: $it") }
            // Continuous sounds: a 3-second taste is enough.
            handler.postDelayed(endPreview, if (Sounds.isContinuous(sound)) 3000L else 6000L)
        }
    }

    private fun stopPreview(ctx: Context?) {
        handler.removeCallbacks(endPreview)
        previewPlayer?.let { runCatching { it.stop() }; it.release() }
        previewPlayer = null
        if (previewRestoreVolume >= 0 && ctx != null) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, previewRestoreVolume, 0) }
        }
        previewRestoreVolume = -1
    }

    private fun stopSound() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    @Suppress("DEPRECATION")
    private fun startVibrate(ctx: Context, plays: Int) {
        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (plays == 0) {
            runCatching { v.vibrate(longArrayOf(0, 700, 300, 700, 300), 0, alarmAttrs) }
        } else {
            val pattern = ArrayList<Long>().apply { add(0L); repeat(plays) { add(250L); add(150L); add(250L); add(450L) } }
            runCatching { v.vibrate(pattern.toLongArray(), -1, alarmAttrs) }
        }
    }

    private fun stopVibrate(ctx: Context) {
        (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.cancel()
    }

    private val torchBlink = object : Runnable {
        override fun run() {
            val ctx = appCtx ?: return
            val id = torchId ?: return
            torchOn = !torchOn
            runCatching { (ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(id, torchOn) }
            handler.postDelayed(this, if (torchOn) 180L else 220L)
        }
    }

    private fun startTorch(ctx: Context) {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        torchId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
        if (torchId != null) handler.post(torchBlink)
    }

    private fun stopTorch(ctx: Context) {
        handler.removeCallbacks(torchBlink)
        val id = torchId ?: return
        runCatching { (ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(id, false) }
        torchOn = false
    }
}
