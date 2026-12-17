// Android Studio project: open this folder in Android Studio.
// :core is plain Kotlin (no Android) and can later move to Kotlin Multiplatform
// for an iPhone app or a server. See docs/iOS.md.
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "emergency-alert"
include(":core", ":app")
