plugins {
    alias(libs.plugins.android.application)
    // The Kotlin Android plugin is deliberately NOT applied. Android Gradle
    // plugin 9.0 and later compile Kotlin themselves ("built-in Kotlin"), and
    // applying org.jetbrains.kotlin.android alongside it is rejected with
    // "The 'org.jetbrains.kotlin.android' plugin is no longer required for
    // Kotlin support since AGP 9.0".
    // Source: developer.android.com/build/migrate-to-built-in-kotlin,
    // read 2026-11-27. Declaring the Compose plugin below also pins the
    // Kotlin Gradle plugin version AGP uses.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.ksp)
}

android {
    namespace = "com.driverledger"
    compileSdk = libs.versions.compileSdk.get().toInt()
    // buildToolsVersion is deliberately not pinned here. AGP 9.5's own default
    // is 36.0.0 (developer.android.com/build/releases/gradle-plugin), and
    // pinning it means every machine and every CI runner must have that exact
    // version installed or the build fails for a reason unrelated to the code.

    defaultConfig {
        applicationId = "com.driverledger"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Only English is shipped today. Listing it keeps the APK from
        // carrying resource folders for languages that have no translations.
        resourceConfigurations += setOf("en")
    }

    // Java 17 is what AGP 9.5 requires. Kotlin's jvmTarget follows this value
    // automatically under built-in Kotlin, so it is not set twice.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        // Release signing is read from the environment or from
        // keystore.properties, and NEVER from a file committed to this
        // repository. See docs/SETUP.md for how to create a key.
        create("release") {
            val properties = java.util.Properties()
            val propertiesFile = rootProject.file("keystore.properties")
            if (propertiesFile.exists()) {
                propertiesFile.inputStream().use { properties.load(it) }
            }

            fun setting(key: String, environmentVariable: String): String? =
                properties.getProperty(key) ?: System.getenv(environmentVariable)

            val storePath = setting("storeFile", "DRIVERLEDGER_STORE_FILE")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = setting("storePassword", "DRIVERLEDGER_STORE_PASSWORD")
                keyAlias = setting("keyAlias", "DRIVERLEDGER_KEY_ALIAS")
                keyPassword = setting("keyPassword", "DRIVERLEDGER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Falls back to an unsigned release build when no key is
            // configured, so that `assembleRelease` still works on a machine
            // that has no signing material. The workflow signs properly.
            signingConfig = signingConfigs.getByName("release")
                .takeIf { it.storeFile != null }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/LICENSE*",
                "/META-INF/DEPENDENCIES",
            )
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        // Accessibility and correctness problems should fail the build.
        checkDependencies = true
    }
}

// Room keeps its generated schemas in the repository so that a change to the
// database is visible in a diff and a migration cannot be forgotten.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    // Every calculation lives in :core, which has no Android dependencies.
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // The app's own unit tests use JUnit 4, because that is what Robolectric
    // and the Compose test rule are built for. The :core module uses JUnit 5;
    // the two do not meet.
    testImplementation(libs.junit4)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
