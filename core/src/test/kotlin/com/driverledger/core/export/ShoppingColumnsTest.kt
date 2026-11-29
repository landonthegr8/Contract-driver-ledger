package com.driverledger.core.export

import com.driverledger.core.calc.Ledger
import com.driverledger.core.demo.DemoData
import com.driverledger.core.track.DriveLeg
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The shop-and-deliver and measured-mileage columns, in the workbook.
 *
 * `tools/verify_export.py` checks the same ground from the outside, with
 * openpyxl, against the committed sample. This checks it from the inside, so a
 * mistake is named in seconds by `./gradlew :core:test` rather than after a
 * build, a regeneration and a Python run.
 */
class ShoppingColumnsTest {

    private fun ledger(): Ledger = DemoData.snapshot().let { snapshot ->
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

    private fun trips(measured: Map<String, Set<DriveLeg>> = DemoData.measuredLegs): Sheet =
        LedgerWorkbook.build(ledger(), measuredLegs = measured)
            .sheets.first { it.name == "Trips" }

    private fun Sheet.headings(): List<String> = columns.map { it.title }

    private fun Sheet.valueAt(tripId: String, heading: String): Cell {
        val idColumn = headings().indexOf("Trip id")
        val column = headings().indexOf(heading)
        assertTrue(column >= 0, "no column called \"$heading\" in ${headings()}")
        val row = rows.first { (it[idColumn] as Cell.Text).value == tripId }
        return row[column]
    }

    @Test
    fun `every column has a heading and every row fills every one of them`() {
        val sheet = trips()
        assertTrue(sheet.headings().none { it.isBlank() })
        assertTrue(
            sheet.rows.all { it.size == sheet.columns.size },
            "a short row shifts every later column by one, silently",
        )
    }

    @Test
    fun `the six new columns are there, in the order a person reads them`() {
        val headings = trips().headings()
        listOf(
            "Walked into store at",
            "Minutes in store",
            "Items",
            "Seconds per item",
            "Pay per item",
            "Mileage measured by phone",
        ).forEach { assertTrue(it in headings, "no \"$it\" column in $headings") }

        // The shopping belongs with the other timestamps, not bolted on the
        // end, and the measured-by column next to the mileage it is about.
        assertTrue(
            headings.indexOf("Walked into store at") > headings.indexOf("Completed at"),
        )
        assertTrue(
            headings.indexOf("Walked into store at") < headings.indexOf("Offered pay"),
        )
        assertEquals(
            headings.indexOf("Mileage source") + 1,
            headings.indexOf("Mileage measured by phone"),
        )
    }

    @Test
    fun `the shop order carries its shopping and an ordinary delivery carries none`() {
        val sheet = trips()

        assertEquals(22, (sheet.valueAt("trip-9", "Minutes in store") as Cell.Number).value.toInt())
        assertEquals(34, (sheet.valueAt("trip-9", "Items") as Cell.Number).value.toInt())
        // Measured from walking into the store: 22 minutes of shopping and 12
        // of driving. Measured from leaving it, the same job reads as 12, and
        // $12 over 12 minutes is $60 an hour.
        assertEquals(34, (sheet.valueAt("trip-9", "Minutes on trip") as Cell.Number).value.toInt())

        // An ordinary delivery leaves all of it blank. A zero would read as
        // "went in and came straight out again".
        listOf("Walked into store at", "Minutes in store", "Items", "Seconds per item",
            "Pay per item").forEach { heading ->
            assertEquals(
                Cell.Blank,
                sheet.valueAt("trip-1", heading),
                "an ordinary delivery must leave \"$heading\" blank",
            )
        }
    }

    @Test
    fun `measured legs are named, and typed ones leave the column blank`() {
        val sheet = trips()
        assertEquals(
            "To the pickup; To the customer",
            (sheet.valueAt("trip-9", "Mileage measured by phone") as Cell.Text).value,
        )
        assertEquals(
            "To the customer",
            (sheet.valueAt("trip-10", "Mileage measured by phone") as Cell.Text).value,
        )
        assertEquals(
            Cell.Blank,
            sheet.valueAt("trip-1", "Mileage measured by phone"),
            "a typed figure is not a defect and does not get a label",
        )
    }

    @Test
    fun `legs are always named in the order they are driven, not the order they arrived`() {
        // The set is unordered. A column that reads "To the customer; To the
        // pickup" on one row and the other way round on the next is not a
        // column anybody can sort or scan.
        val shuffled = mapOf(
            "trip-9" to setOf(DriveLeg.RETURN, DriveLeg.DELIVERY, DriveLeg.PICKUP),
        )
        assertEquals(
            "To the pickup; To the customer; Away afterwards",
            (trips(shuffled).valueAt("trip-9", "Mileage measured by phone") as Cell.Text).value,
        )
    }

    @Test
    fun `with nothing measured the workbook is exactly as it was before any of this`() {
        val sheet = trips(emptyMap())
        assertTrue(
            sheet.rows.all { row ->
                row[sheet.headings().indexOf("Mileage measured by phone")] == Cell.Blank
            },
            "the default must be that nothing claims to have been measured",
        )
    }
}
