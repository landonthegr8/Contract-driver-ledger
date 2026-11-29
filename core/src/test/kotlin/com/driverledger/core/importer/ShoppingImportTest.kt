package com.driverledger.core.importer

import com.driverledger.core.model.TripStatus
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reading a shop-and-deliver order back in.
 *
 * The exported spreadsheet is the only copy of a driver's records that exists
 * outside the app, so what it can and cannot be read back as decides what it
 * actually protects. Until these two fields existed, a driver restoring their
 * own export got the trips back with every minute they spent in a store thrown
 * away — and the hourly figures that came out the other side would have been
 * flattering and wrong, which is the exact fault the shopping fields were
 * added to fix.
 *
 * The fields are named to match the spreadsheet's own column headings, because
 * the driver maps the columns themselves and guessing is work they should not
 * have to do.
 */
class ShoppingImportTest {

    private val zone = ZoneId.of("America/Denver")

    private val mapping = ColumnMapping(
        columns = mapOf(
            TripField.SERVICE to 0,
            TripField.OFFERED_AT to 1,
            TripField.SHOPPING_STARTED_AT to 2,
            TripField.ITEM_COUNT to 3,
            TripField.STARTED_AT to 4,
            TripField.COMPLETED_AT to 5,
            TripField.BASE_PAY to 6,
            TripField.TIPS to 7,
        ),
        defaultStatus = TripStatus.COMPLETED,
        zone = zone,
    )

    private var counter = 0

    private fun importer() = TripImporter(
        mapping = mapping,
        serviceIdFor = { name -> "svc-" + name.lowercase().replace(" ", "-") },
        vehicleId = "veh-1",
        newId = { "imported-${++counter}" },
    )

    private val header =
        "Service,Offer time,Walked into store at,Items,Start time,Finish time," +
            "Base pay,Tips\n"

    @Test
    fun `a shop order comes back with its store time and its items`() {
        val text = header +
            "Spark,2026-11-14 17:00,2026-11-14 17:06,34,2026-11-14 17:41," +
            "2026-11-14 17:55,18.00,6.00\n"

        val result = importer().import(text)
        assertTrue(result.isClean, result.problems.toString())
        assertEquals(1, result.importedCount)

        val trip = result.trips.single()
        assertTrue(trip.isShopAndDeliver)
        assertEquals(34, trip.itemCount)
        // 17:06 to 17:41 in the store.
        assertEquals(2_100L, trip.shoppingDuration?.seconds)
        // And the job is measured from walking in, not from leaving.
        // 17:06 (walking in) to 17:55 (delivered) is 49 minutes.
        assertEquals(2_940L, trip.activeDuration?.seconds)
    }

    @Test
    fun `an ordinary delivery in the same file stays an ordinary delivery`() {
        val text = header +
            "Spark,2026-11-14 17:00,,,2026-11-14 17:10,2026-11-14 17:30,8.00,4.00\n"

        val result = importer().import(text)
        assertTrue(result.isClean, result.problems.toString())

        val trip = result.trips.single()
        assertTrue(!trip.isShopAndDeliver, "blank columns must not invent a shop order")
        assertNull(trip.shoppingDuration)
        assertNull(trip.itemCount)
    }

    @Test
    fun `an item count that is not a whole number is refused by name`() {
        val text = header +
            "Spark,2026-11-14 17:00,2026-11-14 17:06,thirty-four,2026-11-14 17:41," +
            "2026-11-14 17:55,18.00,6.00\n"

        val result = importer().import(text)
        assertEquals(0, result.importedCount)
        val problem = result.problems.single()
        assertEquals("Items", problem.column)
        assertTrue(
            problem.detail.contains("whole number"),
            "the message has to say what is wrong with it: ${problem.detail}",
        )
    }

    @Test
    fun `a negative item count is refused`() {
        val text = header +
            "Spark,2026-11-14 17:00,2026-11-14 17:06,-4,2026-11-14 17:41," +
            "2026-11-14 17:55,18.00,6.00\n"

        val result = importer().import(text)
        assertEquals(0, result.importedCount)
        assertEquals("Items", result.problems.single().column)
    }

    @Test
    fun `shopping that starts before the offer is refused rather than stored`() {
        // The model refuses this. The importer has to turn that into a row
        // problem naming the line, not an exception out of the parse.
        val text = header +
            "Spark,2026-11-14 17:00,2026-11-14 16:40,34,2026-11-14 17:41," +
            "2026-11-14 17:55,18.00,6.00\n"

        val result = importer().import(text)
        assertEquals(0, result.importedCount)
        assertEquals(1, result.problems.size)
        assertEquals(2, result.problems.single().lineNumber, "the line has to be named")
    }

    @Test
    fun `a delivery that starts before the shopping is refused`() {
        val text = header +
            "Spark,2026-11-14 17:00,2026-11-14 17:30,34,2026-11-14 17:10," +
            "2026-11-14 17:55,18.00,6.00\n"

        val result = importer().import(text)
        assertEquals(0, result.importedCount)
        assertEquals(1, result.problems.size)
    }

    @Test
    fun `a bad row does not take the good rows of the same file with it`() {
        val text = header +
            "Spark,2026-11-14 17:00,2026-11-14 17:06,34,2026-11-14 17:41," +
            "2026-11-14 17:55,18.00,6.00\n" +
            "Spark,2026-11-14 18:00,2026-11-14 18:06,nope,2026-11-14 18:41," +
            "2026-11-14 18:55,12.00,3.00\n" +
            "DoorDash,2026-11-14 19:00,2026-11-14 19:06,12,2026-11-14 19:20," +
            "2026-11-14 19:40,9.00,5.00\n"

        val result = importer().import(text)
        assertEquals(2, result.importedCount)
        assertEquals(1, result.skippedCount)
        assertEquals(3, result.rowsRead)
        assertEquals(listOf(34, 12), result.trips.map { it.itemCount })
    }

    @Test
    fun `items with no store time recorded still mark it a shop order`() {
        // Half the information is better than none: a count alone still tells
        // a forty-item order apart from a four-item one.
        val text = header +
            "Spark,2026-11-14 17:00,,34,2026-11-14 17:41,2026-11-14 17:55,18.00,6.00\n"

        val result = importer().import(text)
        assertTrue(result.isClean, result.problems.toString())
        val trip = result.trips.single()
        assertTrue(trip.isShopAndDeliver)
        assertEquals(34, trip.itemCount)
        assertNull(trip.shoppingDuration, "no start means no measured shopping")
    }

    @Test
    fun `every field the exporter writes and the importer reads uses the same heading`() {
        // The driver maps the columns by hand. Where the same thing appears in
        // both the export and the import, the words should match, so there is
        // nothing to work out. These two are the ones added with the shopping,
        // and they are checked here so the next pair added has a precedent.
        assertEquals("Walked into store at", TripField.SHOPPING_STARTED_AT.label)
        assertEquals("Items", TripField.ITEM_COUNT.label)
    }
}
