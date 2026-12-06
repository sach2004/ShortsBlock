plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI passes these so every build has a strictly increasing versionCode (Android refuses downgrades).
val ciVersionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
val ciVersionName = (findProperty("versionName") as String?) ?: "1.1-dev"

android {
    namespace = "dev.ashwin.shortsblock"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.ashwin.shortsblock"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = ciVersionName
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Deliberately unsigned. CI signs it in a separate, isolated job (see .github/workflows/build.yml),
            // so the release key is never present on the machine that runs Gradle and third-party plugins.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    // Don't embed Google's dependency-metadata blob in the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    // Intentionally empty: no third-party code, no analytics, no ad SDKs, no AndroidX. Kotlin stdlib only.
}
