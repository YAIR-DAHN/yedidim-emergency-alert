package il.volunteer.alert

/**
 * Build-time settings for the publisher.
 *
 * DEFAULT_UPDATE_URL: set this once to the address of update.json before
 * building the APK you share (for example a GitHub Releases "latest" link:
 * https://github.com/<user>/<repo>/releases/latest/download/update.json).
 * Every phone with that APK will then find new versions by itself.
 * A volunteer can also set or override the address in the app's settings.
 */
object BuildInfo {
    const val DEFAULT_UPDATE_URL = "https://github.com/YAIR-DAHN/yedidim-emergency-alert/releases/latest/download/update.json"
}
