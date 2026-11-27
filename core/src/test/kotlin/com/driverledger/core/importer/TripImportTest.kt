package com.driverledger.core.importer

import com.driverledger.core.model.TripStatus
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TripImportTest {

    private val zone = ZoneId.of("America/Denver")

    private val mapping = ColumnMapping(
        columns = mapOf(
            TripField.SERVICE to 0,
            TripField.OFFERED_AT to 1,
            TripField.COMPLETED_AT to 2,
            TripField.OFFERED_PAY to 3,
            TripField.BASE_PAY to 4,
            TripField.TIPS to 5,
            TripField.ACTUAL_MILES to 6,
            TripField.STATUS to 7,
        ),
        zone = zone,
    )

    private var counter = 0

    private fun importer(mapping: ColumnMapping = this.mapping) = TripImporter(
        mapping = mapping,
        serviceIdFor = { name -> "svc-" + name.lowercase().replace(" ", "-") },
        vehicleId = "veh-1",
        newId = { "imported-${++counter}" },
    )

    private val header =
        "Service,Offer time,Finish time,Offered pay,Base pay,Tips,Miles,Status\n"

    @Test
    fun `imports a clean file`() {
        val text = header +
            "DoorDash,2026-11-13 16:06,2026-11-13 16:30,$7.25,2.75,6.00,5.8,completed\n" +
            "Uber Eats,2026-11-13 16:44,2026-11-13 17:17,11.40,4.10,8.50,9.4,delivered\n"

        val result = importer().import(text)
        assertTrue(result.isClean, result.problems.toString())
        assertEquals(2, result.importedCount)

        val first = result.trips.first()
        assertEquals("svc-doordash", first.serviceId)
        assertEquals(TripStatus.COMPLETED, first.status)
        assertEquals(Money.parse("7.25"), first.offeredPay)
        assertEquals(Money.parse("2.75"), first.basePay)
        assertEquals(Money.parse("6.00"), first.tips)
        assertEquals(Miles.parse("5.8"), first.actualMiles)
        assertEquals("veh-1", first.vehicleId)
        // 16:06 in Denver is 23:06 UTC.
        assertEquals(Instant.parse("2026-11-13T23:06:00Z"), first.offeredAt)
    }

    @Test
    fun `a bad row is reported and the good rows still import`() {
        val text = header +
            "DoorDash,2026-11-13 16:06,2026-11-13 16:30,7.25,2.75,6.00,5.8,completed\n" +
            "Grubhub,not a date,2026-11-13 17:17,9.75,3.50,7.25,7.1,completed\n" +
            "Uber Eats,2026-11-13 18:00,2026-11-13 18:30,abc,4.10,8.50,9.4,completed\n" +
            "Spark,2026-11-13 19:00,2026-11-13 19:30,6.00,2.00,3.00,-4.0,completed\n"

        val result = importer().import(text)
        assertEquals(1, result.importedCount)
        assertEquals(3, result.skippedCount)
        assertEquals(4, result.rowsRead)

        // Each problem names the line and the column, so it can be fixed.
        assertEquals(listOf(3, 4, 5), result.problems.map { it.lineNumber })
        assertTrue(result.problems[0].detail.contains("not a date"))
        assertTrue(result.problems[1].detail.contains("not an amount of money"))
        assertTrue(result.problems[2].detail.contains("negative"))
        // The problem names the exact column so the driver knows what to fix.
        assertEquals("Delivery miles", result.problems[2].column)
        assertEquals("Offer time", result.problems[0].column)
        assertEquals("Offered pay", result.problems[1].column)
    }

    @Test
    fun `reads the date shapes a download or a spreadsheet produces`() {
        val shapes = listOf(
            "2026-11-13 16:06",
            "2026-11-13T16:06",
            "2026-11-13T16:06:00",
            "11/13/2026 4:06 PM",
            "11/13/2026 16:06",
            "2026/11/13 16:06",
            "Nov 13, 2026 4:06 PM",
        )
        shapes.forEach { shape ->
            val moment = importer().parseMoment(shape)
            assertEquals(
                Instant.parse("2026-11-13T23:06:00Z"),
                moment,
                "failed to read \"$shape\"",
            )
        }
    }

    @Test
    fun `a timestamp carrying its own offset is honoured exactly`() {
        assertEquals(
            Instant.parse("2026-11-13T23:06:00Z"),
            importer().parseMoment("2026-11-13T23:06:00Z"),
        )
        assertEquals(
            Instant.parse("2026-11-13T23:06:00Z"),
            importer().parseMoment("2026-11-13T16:06:00-07:00"),
        )
    }

    @Test
    fun `a date on its own becomes the start of that day in the driver's zone`() {
        assertEquals(
            Instant.parse("2026-11-13T07:00:00Z"),
            importer().parseMoment("2026-11-13"),
        )
    }

    @Test
    fun `nonsense dates are refused rather than guessed at`() {
        listOf("", "   ", "tomorrow", "13/13/2026", "2026-13-45").forEach {
            assertNull(importer().parseMoment(it), "should refuse \"$it\"")
        }
    }

    @Test
    fun `nothing imports at all when a required column is unmapped`() {
        val incomplete = ColumnMapping(columns = mapOf(TripField.OFFERED_PAY to 0), zone = zone)
        val result = importer(incomplete).import(header + "1\n")

        assertEquals(0, result.importedCount)
        assertTrue(result.problems.single().detail.contains("Service"))
        assertTrue(result.problems.single().detail.contains("Nothing was imported"))
    }

    @Test
    fun `a default service covers a file with no service column`() {
        val withDefault = ColumnMapping(
            columns = mapOf(TripField.OFFERED_AT to 0, TripField.BASE_PAY to 1),
            defaultService = "Amazon Flex",
            zone = zone,
        )
        val result = importer(withDefault).import("time,pay\n2026-11-13 16:06,18.00\n")
        assertTrue(result.isClean, result.problems.toString())
        assertEquals("svc-amazon-flex", result.trips.single().serviceId)
        assertEquals(TripStatus.COMPLETED, result.trips.single().status)
    }

    @Test
    fun `a truncated file imports nothing and says why`() {
        val result = importer().import(header + "\"DoorDash,2026-11-13 16:06\n")
        assertEquals(0, result.importedCount)
        assertTrue(result.problems.single().detail.contains("truncated"))
    }

    @Test
    fun `an unknown status is refused rather than quietly treated as completed`() {
        val text = header + "DoorDash,2026-11-13 16:06,,7.25,2.75,6.00,5.8,teleported\n"
        val result = importer().import(text)
        assertEquals(0, result.importedCount)
        assertTrue(result.problems.single().detail.contains("is not a status"))
    }

    @Test
    fun `the many words platforms use for a status are understood`() {
        val expectations = mapOf(
            "completed" to TripStatus.COMPLETED,
            "Delivered" to TripStatus.COMPLETED,
            "DONE" to TripStatus.COMPLETED,
            "paid" to TripStatus.COMPLETED,
            "declined" to TripStatus.DECLINED,
            "rejected" to TripStatus.DECLINED,
            "canceled" to TripStatus.CANCELLED,
            "cancelled" to TripStatus.CANCELLED,
            "in progress" to TripStatus.ACCEPTED,
            "offered" to TripStatus.OFFERED,
        )
        expectations.forEach { (word, expected) ->
            val text = header + "DoorDash,2026-11-13 16:06,,7.25,2.75,6.00,5.8,$word\n"
            val result = importer().import(text)
            assertTrue(result.isClean, "\"$word\" was refused: ${result.problems}")
            assertEquals(expected, result.trips.single().status, "wrong status for \"$word\"")
        }
    }

    @Test
    fun `missing optional values simply stay empty`() {
        val text = header + "DoorDash,2026-11-13 16:06,,,,,,completed\n"
        val result = importer().import(text)
        assertTrue(result.isClean, result.problems.toString())

        val trip = result.trips.single()
        assertEquals(Money.ZERO, trip.offeredPay)
        assertNull(trip.basePay)
        assertNull(trip.tips)
        assertNull(trip.actualMiles)
        assertNull(trip.completedAt)
    }

    @Test
    fun `a short row is not an error, the missing columns are just absent`() {
        val result = importer().import(header + "DoorDash,2026-11-13 16:06\n")
        assertTrue(result.isClean, result.problems.toString())
        assertNotNull(result.trips.single())
    }

    @Test
    fun `an over-long note is trimmed rather than refused`() {
        val withNotes = ColumnMapping(
            columns = mapOf(
                TripField.SERVICE to 0,
                TripField.OFFERED_AT to 1,
                TripField.NOTES to 2,
            ),
            zone = zone,
        )
        val long = "x".repeat(5_000)
        val result = importer(withNotes)
            .import("s,t,n\nDoorDash,2026-11-13 16:06,$long\n")
        assertTrue(result.isClean, result.problems.toString())
        assertEquals(2_000, result.trips.single().notes!!.length)
    }

    @Test
    fun `importing writes nothing anywhere by itself`() {
        // The importer returns records; saving them is a separate, confirmed
        // step in the app. Nothing here touches storage.
        val result = importer().import(
            header + "DoorDash,2026-11-13 16:06,2026-11-13 16:30,7.25,2.75,6.00,5.8,completed\n"
        )
        assertEquals(1, result.trips.size)
        assertEquals("imported-1", result.trips.single().id)
    }

    @Test
    fun `a file with no header row can be imported too`() {
        val text = "DoorDash,2026-11-13 16:06,2026-11-13 16:30,7.25,2.75,6.00,5.8,completed\n"
        val result = importer().import(text, hasHeader = false)
        assertEquals(1, result.importedCount)
    }
}
