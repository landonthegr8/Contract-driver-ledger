import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // No version: it comes from pluginManagement in settings.gradle.kts.
    id("org.jetbrains.kotlin.jvm")
}

// Plain Kotlin/JVM. No Android, no third-party runtime dependencies at all:
// everything here is Kotlin stdlib plus java.base (BigDecimal, java.time,
// java.util.zip). That is what lets the calculations and the spreadsheet
// export be tested on any JDK, and what lets the same code run on Android.

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(false)
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
}

/**
 * Regenerates the sample spreadsheet committed under `samples/` and prints
 * every figure behind it. Needs no Android SDK.
 */
tasks.register<JavaExec>("exportDemo") {
    group = "documentation"
    description = "Writes samples/contract-driver-ledger-sample-export.xlsx from the sample records."
    mainClass.set("com.driverledger.core.tools.DemoExport")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir = rootDir
    args = listOf("samples/contract-driver-ledger-sample-export.xlsx")
}
