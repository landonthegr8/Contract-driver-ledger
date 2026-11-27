// Root build file. No plugins are applied here on purpose: the Android plugin
// must not be resolved unless the :app module is actually part of the build.

// No plugins are declared or applied here, on purpose.
//
// A plugin declared in this file is loaded by the root classloader, which is
// a parent of every module's. The Kotlin plugins and the Android plugin have
// to end up in the SAME loader, because Kotlin's Android support reaches for
// AGP's own classes. Declaring Kotlin here and Android in :app put them in
// parent and child, and CI run 8 died with
// ClassNotFoundException: com.android.build.gradle.BaseExtension.
//
// So all plugin versions live in settings.gradle.kts, and each module asks
// for what it needs by id. See the long note there.

tasks.register("verifyCore") {
    group = "verification"
    description = "Builds and tests the calculation core. Works without an Android SDK."
    dependsOn(":core:test")
}
