// Contract Driver Ledger — Gradle settings.
//
// The :core module is plain Kotlin/JVM and holds every money, mileage and
// profit calculation. It builds and tests with nothing but Maven Central, so
// the numbers can be verified on any machine, including CI containers and
// developer laptops with no Android SDK installed.
//
// The :app module is the Android application. It needs the Android SDK and the
// Android Gradle plugin (served from dl.google.com). It is therefore included
// only when an SDK is actually present, so that `./gradlew :core:test` never
// fails for the wrong reason. Force the behaviour with -Pandroid=true|false.

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        // Google's Maven repository, for the Android Gradle plugin.
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
    }

    // Every plugin version is declared here, and the modules then ask for
    // plugins by id with no version at all.
    //
    // This placement is load-bearing, for two separate reasons.
    //
    // 1. Classloaders. A plugin declared in the ROOT build file is loaded by
    //    the root's classloader, which is a PARENT of each module's. The
    //    Android plugin can only be declared in :app, so if the Kotlin
    //    plugins were declared in the root, Kotlin would sit in the parent
    //    loader and the Android plugin in the child -- and Kotlin's Android
    //    support, which needs com.android.build.gradle.BaseExtension (46
    //    references in Kotlin 2.3.21, 44 in 2.4.21, 1 in KSP 2.3.14), could
    //    not see it. CI run 8 failed exactly that way:
    //    ClassNotFoundException: com.android.build.gradle.BaseExtension.
    //    Declared here, they are all resolved for whichever module asks, so
    //    the Android and Kotlin plugins land in the SAME loader.
    //
    // 2. Versions. Asking for a plugin WITH a version, when a jar containing
    //    that plugin id is already on the classpath, is refused by Gradle:
    //    "already on the classpath with an unknown version, so compatibility
    //    cannot be checked" -- runs 6 and 7. Version-free requests in the
    //    modules avoid that entirely.
    //
    // And unlike a root `plugins { ... apply false }` block, nothing here is
    // resolved until a module actually asks for it. That is what lets
    // :core:test run with no Android SDK and no access to dl.google.com.
    //
    // These versions must match gradle/libs.versions.toml, which carries the
    // reasoning behind each one. A settings file cannot read a version
    // catalogue, so they are repeated here rather than referenced.
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.21"
        id("org.jetbrains.kotlin.android") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
        id("com.google.devtools.ksp") version "2.3.14"
        id("com.android.application") version "8.13.2"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        mavenCentral()
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
    }
}

rootProject.name = "contract-driver-ledger"

include(":core")

// ---- Android module, included only when it can actually be configured -------

val androidSdkPresent: Boolean = run {
    val fromLocalProperties: String? = file("local.properties")
        .takeIf { it.isFile }
        ?.let { propsFile ->
            java.util.Properties()
                .apply { propsFile.inputStream().use { load(it) } }
                .getProperty("sdk.dir")
        }
    val candidate = fromLocalProperties
        ?: System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
    candidate != null && file(candidate).isDirectory
}

val androidOverride: String? = startParameter.projectProperties["android"]

val includeAndroid: Boolean = when (androidOverride?.lowercase()) {
    "true", "yes", "on" -> true
    "false", "no", "off" -> false
    else -> androidSdkPresent
}

if (includeAndroid) {
    include(":app")
} else {
    logger.lifecycle(
        "Contract Driver Ledger: no Android SDK found, so the :app module is skipped. " +
            "The :core calculations still build and test. " +
            "Set sdk.dir in local.properties or ANDROID_HOME, or pass -Pandroid=true, to include it."
    )
}
