// Root build file. No plugins are applied here on purpose: the Android plugin
// must not be resolved unless the :app module is actually part of the build.

// Every Kotlin plugin version is declared here, once, with `apply false`.
//
// This is not tidiness, it is required. Declaring any one of them puts the
// Kotlin Gradle plugin jar on the build classpath for every project. A module
// that then asks for a DIFFERENT plugin id out of that same jar -- say
// org.jetbrains.kotlin.android -- while naming a version is refused by Gradle
// with "already on the classpath with an unknown version, so compatibility
// cannot be checked", because Gradle has a jar but no version recorded for
// that particular id. Declaring each id here records the version, and the
// modules can then ask for them freely.
//
// All three resolve from Maven Central, so :core still builds and tests on a
// machine with no Android SDK and no access to Google's Maven repository. The
// Android and KSP plugins are deliberately NOT listed: AGP comes from
// dl.google.com, and naming it here would make every :core build need that
// host. It is declared in :app, the only module that uses it.
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

tasks.register("verifyCore") {
    group = "verification"
    description = "Builds and tests the calculation core. Works without an Android SDK."
    dependsOn(":core:test")
}
