// Android app. Built here with Android Studio / the Android Gradle Plugin.
// The same sources are also built without Studio by offline-build/build-apk.sh.
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
}

// Signing: create keystore.properties next to settings.gradle.kts with
//   storeFile=/full/path/release.keystore
//   storePassword=...
//   keyAlias=emergency-alert
//   keyPassword=...
// Every update must be signed with the same key, or phones refuse it.
val signing = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "il.volunteer.alert"
    compileSdk = 35

    defaultConfig {
        applicationId = "il.volunteer.alert"
        minSdk = 26
        targetSdk = 34
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "1.0"
    }

    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (signing.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    // Keep the siren uncompressed so it starts instantly.
    androidResources { noCompress += "wav" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }

    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation(project(":core"))
    // Runs the real app code on a simulated phone (see src/test).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
