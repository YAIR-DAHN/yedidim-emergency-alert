package il.volunteer.alert

import android.content.Context
import android.content.SharedPreferences
import il.volunteer.alert.core.AlertLevel
import il.volunteer.alert.core.AppConfig
import il.volunteer.alert.core.ConfigCodec
import il.volunteer.alert.core.Decision
import il.volunteer.alert.core.Defaults
import il.volunteer.alert.core.DuplicateTracker
import il.volunteer.alert.core.Json
import il.volunteer.alert.core.RuleEngine

object Log {
    private const val TAG = "EmergencyAlert"
    fun i(s: String) { android.util.Log.i(TAG, s) }
    fun w(s: String) { android.util.Log.w(TAG, s) }
}

/** One line in the in-app event log. Kept on the phone only. */
data class LogEntry(val at: Long, val chat: String, val level: AlertLevel, val reason: String, val preview: String)

/**
 * Everything the app keeps on the phone: the config, a short event log,
 * message ids already handled, and the sound state to restore after an alarm.
 */
class Store private constructor(ctx: Context) {

    private val prefs: SharedPreferences = ctx.getSharedPreferences("store", Context.MODE_PRIVATE)
    private var cachedConfig: AppConfig? = null
    private var cachedEngine: RuleEngine? = null
    private val duplicates: DuplicateTracker by lazy { loadDuplicates() }

    // ---------------- config ----------------

    @Synchronized
    fun config(): AppConfig {
        cachedConfig?.let { return it }
        val json = prefs.getString(K_CONFIG, null)
        val c = json?.let { runCatching { ConfigCodec.decode(it) }.getOrNull() } ?: Defaults.config()
        cachedConfig = c
        return c
    }

    @Synchronized
    fun saveConfig(c: AppConfig) {
        prefs.edit().putString(K_CONFIG, ConfigCodec.encode(c)).apply()
        cachedConfig = c
        cachedEngine = null
    }

    @Synchronized
    fun engine(): RuleEngine = cachedEngine ?: RuleEngine(config(), duplicates, ::localOffset).also { cachedEngine = it }

    /** The phone's offset from UTC at [t], for night hours. */
    fun localOffset(t: Long): Long = java.util.TimeZone.getDefault().getOffset(t).toLong()

    @Synchronized
    fun persistDuplicates() {
        prefs.edit().putString(K_DUPES, Json.write(duplicates.snapshot(), 0)).apply()
    }

    private fun loadDuplicates(): DuplicateTracker {
        val m = runCatching { Json.parse(prefs.getString(K_DUPES, "{}")!!) as Map<*, *> }.getOrNull().orEmpty()
        return DuplicateTracker(m.entries.mapNotNull { (k, v) -> (v as? Number)?.let { k.toString() to it.toLong() } }.toMap())
    }

    // ---------------- handled message ids ----------------

    private val seen: LinkedHashSet<String> by lazy {
        LinkedHashSet(prefs.getString(K_SEEN, "")!!.split('\n').filter { it.isNotEmpty() })
    }

    /** Returns true the first time a message id is offered, false afterwards. */
    @Synchronized
    fun markSeen(id: String): Boolean {
        if (!seen.add(id)) return false
        while (seen.size > 400) seen.remove(seen.first())
        prefs.edit().putString(K_SEEN, seen.joinToString("\n")).apply()
        return true
    }

    // ---------------- event log ----------------

    @Synchronized
    fun log(d: Decision) {
        val list = logEntries().toMutableList()
        val m = d.message
        list.add(0, LogEntry(System.currentTimeMillis(), m.conversationTitle ?: "?", d.level, d.reason, m.text.take(140)))
        val arr = list.take(40).map {
            linkedMapOf("at" to it.at, "chat" to it.chat, "level" to it.level.name, "reason" to it.reason, "preview" to it.preview)
        }
        prefs.edit().putString(K_LOG, Json.write(arr, 0)).apply()
    }

    @Synchronized
    fun logEntries(): List<LogEntry> =
        runCatching {
            (Json.parse(prefs.getString(K_LOG, "[]")!!) as List<*>).mapNotNull { e ->
                (e as? Map<*, *>)?.let {
                    LogEntry(
                        (it["at"] as Number).toLong(), it["chat"].toString(),
                        AlertLevel.parse(it["level"] as? String, AlertLevel.IGNORE),
                        it["reason"].toString(), it["preview"].toString(),
                    )
                }
            }
        }.getOrDefault(emptyList())

    fun clearLog() { prefs.edit().remove(K_LOG).apply() }

    // ---------------- sound state to restore ----------------

    fun saveRestoreState(s: Map<String, Any?>?) {
        if (s == null) prefs.edit().remove(K_RESTORE).apply()
        else prefs.edit().putString(K_RESTORE, Json.write(s, 0)).commit()
    }

    fun restoreState(): Map<*, *>? =
        prefs.getString(K_RESTORE, null)?.let { runCatching { Json.parse(it) as Map<*, *> }.getOrNull() }

    // ---------------- group activity and first run ----------------

    /** When the last message from a watched group arrived (for the "group may be muted" check). */
    var lastGroupMessageAt: Long
        get() = prefs.getLong(K_LAST_GROUP_MSG, 0)
        set(v) { prefs.edit().putLong(K_LAST_GROUP_MSG, v).apply() }

    /** True once the welcome screens were seen. */
    var welcomeDone: Boolean
        get() = prefs.getBoolean(K_WELCOME, false)
        set(v) { prefs.edit().putBoolean(K_WELCOME, v).apply() }

    // ---------------- updates ----------------

    var pendingUpdateJson: String?
        get() = prefs.getString(K_UPDATE, null)
        set(v) { prefs.edit().putString(K_UPDATE, v).apply() }

    var lastUpdateCheck: Long
        get() = prefs.getLong(K_UPDATE_CHECK, 0)
        set(v) { prefs.edit().putLong(K_UPDATE_CHECK, v).apply() }

    companion object {
        private const val K_CONFIG = "config_json"
        private const val K_DUPES = "duplicates"
        private const val K_SEEN = "seen_ids"
        private const val K_LOG = "event_log"
        private const val K_RESTORE = "restore_state"
        private const val K_UPDATE = "pending_update"
        private const val K_UPDATE_CHECK = "last_update_check"
        private const val K_LAST_GROUP_MSG = "last_group_message_at"
        private const val K_WELCOME = "welcome_done"

        @Volatile private var instance: Store? = null
        fun get(ctx: Context): Store =
            instance ?: synchronized(this) { instance ?: Store(ctx.applicationContext).also { instance = it } }

        /** Tests only: forget the cached instance. */
        internal fun resetForTests() { instance = null }
    }
}
