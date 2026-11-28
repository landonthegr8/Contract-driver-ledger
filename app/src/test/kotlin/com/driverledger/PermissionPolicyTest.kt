package com.driverledger

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Asserts that the app asks for nothing.
 *
 * This is the test that keeps the central privacy promise true. Contract Driver Ledger
 * holds a driver's income, their hours and their mileage, and the reason it can
 * promise that none of it leaves the phone is that it has no way to send it:
 * no INTERNET permission and no storage permission. It does read location, to
 * measure a drive, which is exactly why having no way to transmit matters more
 * rather than less.
 *
 * A promise like that decays the moment someone adds a library that quietly
 * merges a permission into the manifest. So the merged manifest is checked
 * here, and anything that grants a capability fails the build with the list.
 *
 * One entry is expected and is allowed by name. androidx.core declares
 * `<applicationId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` in its own
 * manifest at protectionLevel "signature", so a broadcast receiver registered
 * as not-exported can still be protected on API levels before 33. It is
 * defined by this app for this app: not a platform permission, never shown to
 * the driver, and satisfied only by this app's own signing key. It grants
 * access to nothing outside the app. It was found by building the app in CI,
 * not by reading a manifest, which is why it is named here explicitly rather
 * than waved through by a pattern.
 */
/*
 * These tests run against API 35, not compileSdk 36, because Robolectric's
 * API 36 image needs Java 21 and this project builds on JDK 17. The reason is
 * written out in app/src/test/resources/robolectric.properties, which sets it
 * for every Robolectric test in the module.
 */
@RunWith(RobolectricTestRunner::class)
class PermissionPolicyTest {

    private val packageUnderTest: String
        get() = ApplicationProvider
            .getApplicationContext<android.content.Context>()
            .packageName

    @Test
    fun `the merged manifest declares no permission that grants a capability`() {
        val declared = declaredPermissions()
        val allowed = "$packageUnderTest.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        assertEquals(
            "Only androidx.core's own signature permission may appear, and it " +
                "grants nothing outside the app. Found: $declared",
            emptyList<String>(),
            declared.filterNot { it == allowed },
        )
    }

    @Test
    fun `the only platform permissions are the ones GPS mileage needs`() {
        // This test used to assert that NO android.permission.* appeared at
        // all, and it failed -- correctly and on purpose -- when GPS mileage
        // was added. It is a tripwire, not an obstacle: the point is that
        // adding a permission has to be a decision someone writes down, which
        // is what this list is.
        //
        // Each one, and why it is unavoidable:
        //   ACCESS_FINE_LOCATION    measures the drive.
        //   ACCESS_COARSE_LOCATION  Android 12+ refuses a fine-location
        //                           request that does not also ask for coarse.
        //   FOREGROUND_SERVICE      keeps measuring once Maps is in front.
        //   FOREGROUND_SERVICE_LOCATION  required for that service's type
        //                           from Android 14.
        //   POST_NOTIFICATIONS      the recording notice. The app refuses to
        //                           record without it, so GPS is never read
        //                           with nothing on screen saying so.
        val allowed = setOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_LOCATION",
            "android.permission.POST_NOTIFICATIONS",
        )
        val declared = declaredPermissions().filter { it.startsWith("android.permission.") }
        assertEquals(
            "An unlisted platform permission appeared. Add it here only with a " +
                "reason worth reading. Found: $declared",
            emptyList<String>(),
            declared.filterNot { it in allowed },
        )
    }

    @Test
    fun `there is still no permission that could send a record anywhere`() {
        // The promise that survives GPS, and the one that makes GPS safe to
        // offer at all: a trace of everywhere the driver went cannot leave the
        // phone, because the app has no way to transmit anything.
        val declared = declaredPermissions()
        listOf(
            android.Manifest.permission.INTERNET,
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
        ).forEach { forbidden ->
            assertFalse(
                "$forbidden must never be declared. Found: $declared",
                declared.contains(forbidden),
            )
        }
    }

    private fun declaredPermissions(): List<String> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        return info.requestedPermissions?.toList().orEmpty()
    }

    @Test
    fun `there is no internet permission, so records cannot be sent anywhere`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val granted = context.checkPermission(
            android.Manifest.permission.INTERNET,
            android.os.Process.myPid(),
            android.os.Process.myUid(),
        )
        assertEquals(PackageManager.PERMISSION_DENIED, granted)
    }

    @Test
    fun `backup stays on, because a device-to-device transfer needs it`() {
        // allowBackup stays true so that setting up a new phone from the old
        // one brings the records across. What keeps the records out of the
        // CLOUD leg is the two rules files, checked below.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.applicationInfo
        assertEquals(
            "allowBackup must stay on for device-to-device transfer",
            android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP,
            info.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP,
        )
    }

    /**
     * The backup split, checked where it is actually written down.
     *
     * `ApplicationInfo` has no public field for the dataExtractionRules
     * resource. An earlier version of this test referred to one, which is why
     * it did not compile. So the manifest and the two rules files are read as
     * files instead, and this is honest about what that proves: that the
     * repository still declares the split and still says what SECURITY.md
     * claims. Whether Android honours the rules is Android's contract and not
     * something a unit test on a workstation can demonstrate.
     */
    @Test
    fun `the manifest declares both backup rule files`() {
        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
        assertTrue(
            "android:dataExtractionRules must stay declared, for Android 12 and later",
            manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""),
        )
        assertTrue(
            "android:fullBackupContent must stay declared, for Android 11 and earlier",
            manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""),
        )
    }

    @Test
    fun `the database is kept out of cloud backup but moves between phones`() {
        val rules = moduleFile("src/main/res/xml/data_extraction_rules.xml").readText()
        val cloud = rules.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transfer = rules
            .substringAfter("<device-transfer>")
            .substringBefore("</device-transfer>")
        assertTrue(
            "cloud-backup must exclude the database. Found: $cloud",
            cloud.contains("<exclude domain=\"database\""),
        )
        assertTrue(
            "device-transfer must include the database. Found: $transfer",
            transfer.contains("<include domain=\"database\""),
        )
    }

    @Test
    fun `on Android 11 and earlier, where the two cannot be told apart, nothing is backed up`() {
        val old = moduleFile("src/main/res/xml/backup_rules.xml").readText()
        assertTrue(
            "the pre-12 rules must exclude the database. Found: $old",
            old.contains("<exclude domain=\"database\""),
        )
        assertFalse(
            "the pre-12 rules must include nothing, since a cloud backup " +
                "cannot be distinguished there. Found: $old",
            old.contains("<include"),
        )
    }

    /**
     * Finds a file in the :app module whatever directory the test runs from.
     *
     * Gradle starts a test with the module directory as its working directory,
     * but that is a default rather than a promise, so the likely places are
     * tried and the failure names where it looked.
     */
    private fun moduleFile(relative: String): java.io.File {
        val candidates = listOf(relative, "app/$relative", "../app/$relative")
            .map { java.io.File(it) }
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "Could not find $relative. Working directory is " +
                    java.io.File(".").absolutePath + ". Tried: " +
                    candidates.joinToString { it.absolutePath }
            )
    }
}
