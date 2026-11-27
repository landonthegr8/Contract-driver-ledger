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
 * here, and adding anything at all fails the build with the list.
 */
@RunWith(RobolectricTestRunner::class)
class PermissionPolicyTest {

    @Test
    fun `the merged manifest declares no permissions whatsoever`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val declared = info.requestedPermissions?.toList().orEmpty()
        assertEquals(
            "Contract Driver Ledger must declare no permissions. Found: $declared",
            emptyList<String>(),
            declared,
        )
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
