// Platform-neutral core: message parsing, rules and config.
// Pure Kotlin with no Android dependencies, so it can later move to
// Kotlin Multiplatform for an iPhone build or a server.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { kotlin("jvm") }

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_1_8)
        // Keep the generated code within what older Kotlin runtimes offer.
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_8)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_8)
        // Plain classes instead of invokedynamic, so the old dx dexer can read them.
        freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class")
    }
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    // Shared test vectors that any future port (iOS, server) must also pass.
    systemProperty("spec.dir", rootProject.file("../spec").takeIf { it.exists() }?.absolutePath
        ?: project.file("../spec").absolutePath)
}
