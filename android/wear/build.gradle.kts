plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.nullhundert.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    buildFeatures {
        compose = true
    }

    defaultConfig {
        // Gleicher Name und gleicher Schlüssel wie die Handy-App, sonst dürfen beide nicht miteinander reden
        applicationId = "de.nullhundert.app"
        minSdk = 30
        targetSdk = 34
        versionCode = 100_020 // Handy-Nummer mit 100 000 davor
        versionName = "1.14.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}
