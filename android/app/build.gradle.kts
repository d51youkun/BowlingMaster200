plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.d51youkun.bowlingmaster200"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.d51youkun.bowlingmaster200"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        // ML Kit native libs are large; ship ARM only (real devices).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Fixed debug-grade signing key committed in the repo so every CI
    // build carries the same signature: updates install over the
    // previous version and keep data. Not a private release key.
    signingConfigs {
        create("fixedDebug") {
            storeFile = file("../keystore/debug.p12")
            storePassword = "android"
            storeType = "PKCS12"
            keyAlias = "bowlingmaster200"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixedDebug")
        }
        release {
            signingConfig = signingConfigs.getByName("fixedDebug")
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
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    // ML Kit text recognition (bundled model, works offline)
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
