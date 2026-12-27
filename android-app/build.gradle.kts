buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Gleiche Version wie das Compose-Plugin, sonst passt der in AGP eingebaute Kotlin-Compiler nicht dazu.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}

plugins {
    // Ab AGP 9 ist Kotlin eingebaut, ein eigenes Kotlin-Plugin ist nicht nötig.
    id("com.android.application") version "9.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}
