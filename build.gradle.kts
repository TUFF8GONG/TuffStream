buildscript {
    repositories { google() }
    dependencies {
        // Kotlin 2.3 meta verisini okuyabilen R8 (AGP'nin getirdiği R8 2.2'de takılır)
        classpath("com.android.tools:r8:8.13.23")
    }
}
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
}
