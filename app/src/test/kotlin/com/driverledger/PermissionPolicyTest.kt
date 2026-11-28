package com.driverledger

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Asserts that the app asks for nothing.
 *
 * This is the test that keeps the central privacy promise true. Contract Driver Ledger
 * holds a driver's income, their hours and their mileage, and the reason it can
 * promise that none of it leaves the phone is that it has no way to send it:
 * no INTERNET permission, no location, no storage.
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
    fun `no permission defined by the Android platform is declared`() {
        // The distinction that matters. A platform permission is a capability
        // the system hands out -- the network, the location, another app's
        // data. The app has none, and that is what makes "nothing leaves the
        // phone" a fact about the build rather than an intention.
        val declared = declaredPermissions()
        assertEquals(
            "No android.permission.* may be declared. Found: $declared",
            emptyList<String>(),
            declared.filter { it.startsWith("android.permission.") },
        )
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
    fun `cloud backup is switched off for the database`() {
        // The records are excluded from cloud backup on purpose, so a driver's
        // earnings are not copied to a Google account. Device-to-device
        // transfer is allowed, which is a direct move between their own
        // phones. See res/xml/data_extraction_rules.xml.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.applicationInfo

        // allowBackup stays true so that device-to-device transfer works; the
        // rules in res/xml/data_extraction_rules.xml are what exclude the
        // database from the cloud leg.
        assertEquals(
            "allowBackup must stay on for device-to-device transfer",
            android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP,
            info.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP,
        )
        // And the rules resource must actually be attached, or the exclusions
        // above are not in force at all.
        assertNotEquals(
            "dataExtractionRules must be declared in the manifest",
            0,
            info.dataExtractionRulesRes,
        )
    }
}
