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
        versionCode = 38
        versionName = "1.28.3"
        // Schlüssel für Google Maps, kommt beim Bauen auf GitHub aus den Secrets. Ohne ihn zeigt die App die Karte von OpenStreetMap.
        val mapsKey = System.getenv("MAPS_API_KEY").orEmpty()
        manifestPlaceholders["mapsKey"] = mapsKey
        buildConfigField("boolean", "GOOGLE_MAPS", "${mapsKey.isNotEmpty()}")
        ndk {
            // Handys und Emulator, die Karte bringt je Prozessor eigenen Code mit
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // Für Google Play. Schlüssel und Passwort kommen nur beim Bauen auf GitHub aus den Secrets, siehe .github/workflows/play.yml
    val keyFile = System.getenv("UPLOAD_KEYSTORE")
    signingConfigs {
        if (keyFile != null) create("play") {
            storeFile = file(keyFile)
            storePassword = System.getenv("UPLOAD_PASSWORD")
            keyAlias = System.getenv("UPLOAD_ALIAS")
            keyPassword = System.getenv("UPLOAD_PASSWORD")
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("play") }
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
    // Google-Bibliotheken bringen sonst eine alte Fassung mit, die sich nicht mit den Abfragen von Rechten verträgt
    implementation("androidx.fragment:fragment:1.8.9")
    // Karte, sobald es einen Schlüssel gibt
    implementation("com.google.android.gms:play-services-maps:19.2.0")
    // Karte ohne Konto und Schlüssel
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.1")
}
