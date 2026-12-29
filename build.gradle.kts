buildscript {
    // The Android plugin comes with an older Kotlin. This makes it use the one in the version catalogue.
    dependencies { classpath(libs.kotlin.gradle) }
}

plugins {
    alias(libs.plugins.android) apply false
    alias(libs.plugins.compose) apply false
}
