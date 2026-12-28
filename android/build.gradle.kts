buildscript {
    dependencies {
        // The Android Gradle Plugin compiles Kotlin itself, with an older Kotlin unless a newer one is named here.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.aboutlibraries.android) apply false
}
