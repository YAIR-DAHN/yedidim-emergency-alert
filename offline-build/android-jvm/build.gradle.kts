import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { kotlin("jvm") }

val androidJar = providers.gradleProperty("androidJar")
    .orElse("/usr/lib/android-sdk/platforms/android-23/android.jar").get()
val generatedR = providers.gradleProperty("generatedR")
    .orElse(layout.buildDirectory.dir("gen-r").get().asFile.path).get()

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

sourceSets {
    main {
        kotlin.srcDir("../../app/src/main/java")
        java.srcDir(generatedR)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_1_8)
        // Keep the generated code within what older Kotlin runtimes offer.
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_8)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_8)
        freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class", "-Xno-param-assertions", "-Xno-call-assertions")
    }
}

dependencies {
    compileOnly(files(androidJar))
    implementation(project(":core"))
}

// Collects every jar that must go into classes.dex.
tasks.register<Sync>("dexInputs") {
    dependsOn("jar")
    from(tasks.named("jar"))
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("dex-inputs"))
}
