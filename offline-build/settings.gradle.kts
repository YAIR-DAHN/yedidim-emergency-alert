// Offline build used to produce the APK without the Android Gradle Plugin.
// It compiles the same sources as the Android Studio project (../app, ../core)
// against the platform android.jar; build-apk.sh then packages, dexes and signs.
pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
dependencyResolutionManagement { repositories { mavenCentral() } }
rootProject.name = "emergency-alert-offline"
include(":core")
project(":core").projectDir = file("../core")
include(":androidApp")
project(":androidApp").projectDir = file("android-jvm")
