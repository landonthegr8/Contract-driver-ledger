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
