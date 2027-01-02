plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
}

// The Release workflow raises this.
val appVersion = "1.1.1"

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
        // As fast as a release, and it takes the place of a debug build with everything that's saved in it.
        create("trial") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // The map library is large, so it's only included for the processors in today's phones, and compressed.
    defaultConfig.ndk.abiFilters += "arm64-v8a"
    packaging.jniLibs.useLegacyPackaging = true

    buildFeatures { compose = true }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            // The README's screenshots are checked by the tests, and drawn again with -PupdateScreenshots.
            val screenshots = rootDir.resolve(".github/screenshots")
            it.inputs.dir(screenshots).withPathSensitivity(PathSensitivity.RELATIVE)
            it.systemProperty("screenshots", screenshots.path)
            it.systemProperty("updateScreenshots", providers.gradleProperty("updateScreenshots").isPresent)
        }
    }

    lint {
        warningsAsErrors = true
        // Dependabot looks after versions.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
        // MapLibre brings a check for its own logger, and only phones are supported.
        disable += setOf("LogNotTimber", "ChromeOsAbiSupport")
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
    implementation(libs.maplibre)
    implementation(libs.window)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.window.testing)
}
