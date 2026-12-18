package il.volunteer.alert

/**
 * Build-time settings for the publisher.
 *
 * DEFAULT_UPDATE_URL: the address of update.json. Since 1.6 it is the dist/
 * folder of the GitHub repository, so publishing an update is a plain push
 * (tools/publish.sh). Every phone with this APK finds new versions by itself.
 * A volunteer can also set or override the address in the app's settings.
 */
object BuildInfo {
    const val DEFAULT_UPDATE_URL = "https://raw.githubusercontent.com/YAIR-DAHN/yedidim-emergency-alert/main/dist/update.json"
}
