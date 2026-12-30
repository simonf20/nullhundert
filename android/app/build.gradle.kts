plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.nullhundert.app"
    // Android 17
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    buildFeatures {
        compose = true
        buildConfig = true // Die Test-APK hat Pro immer
    }

    defaultConfig {
        applicationId = "de.nullhundert.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 25
        versionName = "1.19.0"
        ndk {
            // Handys und Emulator, die Karte bringt je Prozessor eigenen Code mit
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // Gepackter Code macht die APK beim Laden halb so groß
    packaging {
        jniLibs.useLegacyPackaging = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.0")
    // Austausch mit der Uhr
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    // Pro kaufen über Google Play
    implementation("com.android.billingclient:billing-ktx:9.2.1")
    // Karte ohne Konto und Schlüssel
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.1")
}
