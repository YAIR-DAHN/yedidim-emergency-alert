package il.volunteer.alert.core

/**
 * Over-the-air updates without an app store.
 *
 * The publisher hosts a small update.json next to the APK, for example on
 * GitHub Releases:
 *
 * {
 *   "versionCode": 3,
 *   "versionName": "1.2",
 *   "apkUrl": "https://.../emergency-alert-1.2.apk",
 *   "sha256": "<hex>",
 *   "notes": "מה חדש בגרסה",
 *   "minSupportedVersionCode": 1
 * }
 *
 * The app compares versionCode with its own, downloads the APK, checks the
 * SHA-256, and hands it to the system installer. Android itself refuses an
 * update signed with a different key, so only the original publisher can
 * ship updates.
 */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String,
    /** Installs older than this are told the update is required. */
    val minSupportedVersionCode: Int,
) {
    fun isNewerThan(installedVersionCode: Int) = versionCode > installedVersionCode
    fun isRequiredFor(installedVersionCode: Int) = installedVersionCode < minSupportedVersionCode

    companion object {
        fun parse(json: String): UpdateInfo {
            val m = Json.parse(json) as? Map<*, *> ?: throw Json.ParseException("update.json אינו אובייקט")
            val code = (m["versionCode"] as? Number)?.toInt() ?: throw Json.ParseException("חסר versionCode")
            val url = (m["apkUrl"] as? String)?.trim().orEmpty()
            if (!url.startsWith("https://")) throw Json.ParseException("apkUrl חייב להתחיל ב-https://")
            val sha = (m["sha256"] as? String)?.trim()?.lowercase().orEmpty()
            if (!sha.matches(Regex("[0-9a-f]{64}"))) throw Json.ParseException("sha256 חסר או לא תקין")
            return UpdateInfo(
                versionCode = code,
                versionName = (m["versionName"] as? String) ?: code.toString(),
                apkUrl = url,
                sha256 = sha,
                notes = (m["notes"] as? String).orEmpty(),
                minSupportedVersionCode = (m["minSupportedVersionCode"] as? Number)?.toInt() ?: 0,
            )
        }

        fun toJson(u: UpdateInfo): String = Json.write(
            linkedMapOf(
                "versionCode" to u.versionCode,
                "versionName" to u.versionName,
                "apkUrl" to u.apkUrl,
                "sha256" to u.sha256,
                "notes" to u.notes,
                "minSupportedVersionCode" to u.minSupportedVersionCode,
            )
        )
    }
}
