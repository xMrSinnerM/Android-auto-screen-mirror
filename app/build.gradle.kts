plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.xmrsinnerm.screenmirror"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.xmrsinnerm.screenmirror"
        // API 29: ImageReader usage flags + Bitmap.wrapHardwareBuffer for zero-copy frames.
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    // A fixed key, committed on purpose: CI otherwise makes a new debug key on every run, and
    // Android refuses to install a build over one signed with a different key ("App not
    // installed"). This key protects nothing; it only keeps sideloaded updates installable.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Sideload-only prototype: sign release with the debug key so `assembleRelease` is installable.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // full: car touch control via an AccessibilityService.
    // lite: mirroring only. No accessibility service, so Play Protect's sideload block
    //       ("App blocked to protect your device") does not trigger on it.
    flavorDimensions += "input"
    productFlavors {
        create("full") {
            dimension = "input"
            buildConfigField("boolean", "TOUCH_INPUT", "true")
        }
        create("lite") {
            dimension = "input"
            versionNameSuffix = "-lite"
            buildConfigField("boolean", "TOUCH_INPUT", "false")
        }
        // parked: an activity shown on the car display as a parked app (CAR_LAUNCHER). Android
        //         Auto only supports this on Android 15+ phones. No Car App service, no touch control.
        create("parked") {
            dimension = "input"
            minSdk = 35
            // Own package name, so it never clashes with an older full/lite install.
            applicationIdSuffix = ".parked"
            versionNameSuffix = "-parked"
            buildConfigField("boolean", "TOUCH_INPUT", "false")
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
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
