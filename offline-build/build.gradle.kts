plugins { kotlin("jvm") version "2.1.21" apply false }

// See gradle.properties: an invokedynamic-free stdlib for the dx dexer.
subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        dependencies { "implementation"("org.jetbrains.kotlin:kotlin-stdlib:1.7.22") }
    }
}
