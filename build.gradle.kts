plugins {
    id("com.android.application") version "9.0.1" apply false
    // Compose compiler plugin required for Kotlin 2.x projects using Compose.
    // Version must match the Kotlin Gradle Plugin version used by AGP built-in Kotlin (2.2.10).
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    // KSP 2.3.1+ is required with AGP 9 built-in Kotlin; older KSP registers generated Room sources via kotlin.sourceSets, which AGP 9 rejects.
    id("com.google.devtools.ksp") version "2.3.6" apply false
}
