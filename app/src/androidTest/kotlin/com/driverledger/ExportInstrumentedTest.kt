package com.driverledger

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.driverledger.core.calc.Ledger
import com.driverledger.core.demo.DemoData
import com.driverledger.core.export.LedgerWorkbook
import com.driverledger.core.export.XlsxWriter
import com.driverledger.export.ExportWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipFile

/**
 * Writes a real spreadsheet to real storage on a real device, then reads the
 * archive back.
 *
 * The unit tests check the bytes the writer produces. This checks the bit the
 * unit tests cannot: that the file lands on an Android file system, intact,
 * and that Android's own ZIP reader can open it.
 */
@RunWith(AndroidJUnit4::class)
class ExportInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun demoLedger(): Ledger = DemoData.snapshot().let { snapshot ->
        Ledger.build(
            trips = snapshot.trips,
            shifts = snapshot.shifts,
            services = snapshot.services,
            vehicles = snapshot.vehicles,
            fuelPurchases = snapshot.fuelPurchases,
            costRules = snapshot.costRules,
            zone = DemoData.ZONE,
        )
    }

    @Test
    fun writesAWorkbookAndroidsZipReaderCanOpen() {
        val target = File(context.cacheDir, "export-test.xlsx")
        target.delete()

        target.outputStream().use { stream ->
            XlsxWriter.write(LedgerWorkbook.build(demoLedger()), stream)
        }

        assertTrue("the file should exist", target.isFile)
        assertTrue("and should not be empty", target.length() > 2_000)

        ZipFile(target).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertTrue("[Content_Types].xml" in names)
            assertTrue("xl/workbook.xml" in names)
            assertTrue("xl/styles.xml" in names)
            assertTrue(names.any { it.startsWith("xl/worksheets/sheet") })

            // Every part must be readable, not just listed.
            zip.entries().toList().forEach { entry ->
                zip.getInputStream(entry).use { input ->
                    assertTrue(
                        "part ${entry.name} should have content",
                        input.readBytes().isNotEmpty(),
                    )
                }
            }
        }
        target.delete()
    }

    @Test
    fun theSuggestedFileNameIsUsableOnAndroid() {
        val name = ExportWriter.suggestedFileName()
        assertTrue(name.endsWith(".xlsx"))
        // Characters Android's file pickers and SAF providers reject.
        listOf('/', '\\', ':', '*', '?', '"', '<', '>', '|').forEach { bad ->
            assertTrue("file name must not contain $bad", bad !in name)
        }
    }

    @Test
    fun aFullDiskIsReportedRatherThanLeavingAHalfWrittenFile() {
        // A stream that fails part-way is exactly what a full disk looks like.
        val failing = object : OutputStream() {
            private var written = 0
            override fun write(b: Int) {
                if (written++ > 400) throw IOException("ENOSPC: No space left on device")
            }
        }
        val thrown = try {
            XlsxWriter.write(LedgerWorkbook.build(demoLedger()), failing)
            null
        } catch (problem: IOException) {
            problem
        }
        assertTrue("the failure must reach the caller", thrown is IOException)
        assertTrue(thrown!!.message!!.contains("No space left"))
    }

    @Test
    fun exportingAnEmptyLedgerStillProducesAValidFile() {
        val target = File(context.cacheDir, "export-empty.xlsx")
        target.delete()
        val empty = Ledger.build(trips = emptyList(), zone = DemoData.ZONE)

        target.outputStream().use { stream ->
            XlsxWriter.write(LedgerWorkbook.build(empty), stream)
        }

        ZipFile(target).use { zip ->
            assertEquals(
                "workbook part should be present",
                true,
                zip.getEntry("xl/workbook.xml") != null,
            )
        }
        target.delete()
    }
}
