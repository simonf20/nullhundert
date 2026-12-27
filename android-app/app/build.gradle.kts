plugins {
    id("com.android.application")
}

android {
    namespace = "de.nullhundert.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.nullhundert.app"
        minSdk = 28
        targetSdk = 34
        versionCode = 5
        versionName = "1.3.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
