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
        versionCode = 4
        versionName = "0.4.0"
        // Vosk ships native code. The car is ARM64; x86_64 is only for the test emulator.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    // Test builds are signed with a fixed, public key so that every build can be installed over
    // the previous one. Release builds use a private key given through environment variables.
    signingConfigs {
        getByName("debug") {
            storeFile = file("test-signing.jks")
            storePassword = "drivedeck"
            keyAlias = "drivedeck-test"
            keyPassword = "drivedeck"
        }
        val releaseStore = System.getenv("DRIVEDECK_KEYSTORE")
        if (releaseStore != null) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = System.getenv("DRIVEDECK_STORE_PASSWORD")
                keyAlias = System.getenv("DRIVEDECK_KEY_ALIAS")
                keyPassword = System.getenv("DRIVEDECK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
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

// The UI uses plain framework views on purpose. The only runtime dependency is Vosk (Apache 2.0)
// for offline Arabic recognition. JUnit is only used for the unit tests of the voice parser.
dependencies {
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub on the JVM. The cloud reply parser needs a real one in tests.
    testImplementation("org.json:json:20231013")
}
