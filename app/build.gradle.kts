plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
}

// The Release workflow raises this.
val appVersion = "0.1.0"

android {
    namespace = "au.buzzmoody.overhead"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "au.buzzmoody.overhead"
        minSdk = 35
        targetSdk = 37
        versionName = appVersion
        versionCode = appVersion.split(".").fold(0) { code, part -> code * 1000 + part.toInt() }.coerceAtLeast(1)
    }

    // Set by the Release workflow. Without them, the release build isn't signed.
    val keystore = providers.environmentVariable("KEYSTORE_FILE").orNull
    if (keystore != null) {
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = providers.environmentVariable("KEYSTORE_PASSWORD").get()
            keyAlias = "overhead"
            keyPassword = storePassword
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures { compose = true }

    lint {
        warningsAsErrors = true
        // Dependabot looks after versions.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.service)
    implementation(libs.coroutines)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
