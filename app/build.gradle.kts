plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.drivedeck"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.drivedeck"
        // BYD DiLink 3 (Android 10) sideloading needs minSdk <= 29 and targetSdk <= 33.
        minSdk = 29
        targetSdk = 33
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
    }
}

// No runtime dependencies on purpose: the UI uses plain framework views, so the APK stays
// small and easy to sideload. JUnit is only used for the unit tests of the voice parser.
dependencies {
    testImplementation("junit:junit:4.13.2")
}
