// Root build file. No plugins are applied here on purpose: the Android plugin
// must not be resolved unless the :app module is actually part of the build.

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}

tasks.register("verifyCore") {
    group = "verification"
    description = "Builds and tests the calculation core. Works without an Android SDK."
    dependsOn(":core:test")
}
