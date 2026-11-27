package com.driverledger.core.export

import com.driverledger.core.calc.Ledger
import com.driverledger.core.demo.DemoData
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class XlsxWriterTest {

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

    private fun writeDemo(): ByteArray {
        val out = ByteArrayOutputStream()
        XlsxWriter.write(LedgerWorkbook.build(ledger()), out)
        return out.toByteArray()
    }

    private fun entries(bytes: ByteArray): Map<String, String> {
        val found = linkedMapOf<String, String>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                found[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        return found
    }

    // ---- the container ------------------------------------------------------

    @Test
    fun `the file is a zip archive, which is what xlsx is`() {
        val bytes = writeDemo()
        assertTrue(bytes.size > 2_000, "suspiciously small workbook: ${bytes.size} bytes")
        // Local file header signature "PK\u0003\u0004".
        assertEquals(0x50, bytes[0].toInt() and 0xFF)
        assertEquals(0x4B, bytes[1].toInt() and 0xFF)
        assertEquals(0x03, bytes[2].toInt() and 0xFF)
        assertEquals(0x04, bytes[3].toInt() and 0xFF)
    }

    @Test
    fun `every part a spreadsheet needs is present`() {
        val parts = entries(writeDemo()).keys
        listOf(
            "[Content_Types].xml",
            "_rels/.rels",
            "docProps/core.xml",
            "docProps/app.xml",
            "xl/workbook.xml",
            "xl/_rels/workbook.xml.rels",
            "xl/styles.xml",
            "xl/worksheets/sheet1.xml",
        ).forEach { required ->
            assertTrue(required in parts, "missing part $required; found $parts")
        }
    }

    @Test
    fun `there is one worksheet part for every sheet, and a relationship for each`() {
        val workbook = LedgerWorkbook.build(ledger())
        val parts = entries(writeDemo())
        val sheetParts = parts.keys.filter { it.startsWith("xl/worksheets/sheet") }
        assertEquals(workbook.sheets.size, sheetParts.size)

        val rels = parts.getValue("xl/_rels/workbook.xml.rels")
        workbook.sheets.indices.forEach { index ->
            assertTrue(rels.contains("worksheets/sheet${index + 1}.xml"))
        }
        assertTrue(rels.contains("styles.xml"))
    }

    @Test
    fun `the sheets are named and declared in order`() {
        val workbook = LedgerWorkbook.build(ledger())
        val declared = entries(writeDemo()).getValue("xl/workbook.xml")
        workbook.sheets.forEachIndexed { index, sheet ->
            assertTrue(
                declared.contains("""name="${sheet.name}" sheetId="${index + 1}""""),
                "sheet ${sheet.name} not declared in order",
            )
        }
    }

    @Test
    fun `the workbook carries the sheets the brief asks for`() {
        val names = LedgerWorkbook.build(ledger()).sheets.map { it.name }
        listOf("Trips", "Fuel", "Shifts", "Daily", "Weekly", "Monthly", "Operating costs")
            .forEach { expected -> assertTrue(expected in names, "no $expected sheet in $names") }
        assertTrue(names.any { it.startsWith("How numbers") })
    }

    @Test
    fun `the trips sheet has a row for every live trip plus a heading`() {
        val built = ledger()
        val sheet = LedgerWorkbook.build(built).sheets.first { it.name == "Trips" }
        assertEquals(built.trips.size, sheet.rows.size)
        // Every row has at most one cell per column.
        assertTrue(sheet.rows.all { it.size <= sheet.columns.size })

        val xml = entries(writeDemo()).getValue("xl/worksheets/sheet1.xml")
        // Heading row plus one row per trip.
        assertEquals(built.trips.size + 1, Regex("""<row r="\d+">""").findAll(xml).count())
    }

    // ---- the content --------------------------------------------------------

    @Test
    fun `money is written as a number, not as text`() {
        val xml = entries(writeDemo()).getValue("xl/worksheets/sheet1.xml")
        // A money cell carries a bare <v> value and a style, with no t="inlineStr".
        assertTrue(Regex("""<c r="[A-Z]+\d+" s="2"><v>-?\d+\.\d{2}</v></c>""").containsMatchIn(xml))
    }

    @Test
    fun `the number formats a driver needs are declared`() {
        val styles = entries(writeDemo()).getValue("xl/styles.xml")
        assertTrue(styles.contains("""numFmtId="164""""))   // money
        assertTrue(styles.contains("""numFmtId="166""""))   // date and time
        assertTrue(styles.contains("""numFmtId="167""""))   // percentage
        assertTrue(styles.contains("#,##0.000"))            // miles
    }

    @Test
    fun `the heading row is frozen and filterable`() {
        val xml = entries(writeDemo()).getValue("xl/worksheets/sheet1.xml")
        assertTrue(xml.contains("""state="frozen""""))
        assertTrue(xml.contains("<autoFilter"))
    }

    // ---- dates --------------------------------------------------------------

    @Test
    fun `dates become the serial numbers spreadsheets expect`() {
        // The epoch itself.
        assertEquals(
            BigDecimal("1"),
            XlsxWriter.serial(LocalDateTime.of(1899, 12, 31, 0, 0)),
        )
        // A date every spreadsheet agrees on: 2026-11-13 is serial 46339.
        assertEquals(
            BigDecimal("46339"),
            XlsxWriter.serial(LocalDateTime.of(2026, 11, 13, 0, 0)),
        )
        // Midday is exactly half a day on.
        assertEquals(
            BigDecimal("46339.5"),
            XlsxWriter.serial(LocalDateTime.of(2026, 11, 13, 12, 0)),
        )
    }

    // ---- defensive text handling -------------------------------------------

    @Test
    fun `characters that would break the xml are escaped`() {
        assertEquals("a &amp; b", XlsxWriter.escape("a & b"))
        assertEquals("&lt;tag&gt;", XlsxWriter.escape("<tag>"))
        assertEquals("&quot;quoted&quot;", XlsxWriter.escape("\"quoted\""))
        assertEquals("it&apos;s", XlsxWriter.escape("it's"))
    }

    @Test
    fun `a control character in a note cannot break the whole workbook`() {
        assertEquals("ab", XlsxWriter.escape("a\u0000b"))
        assertEquals("a\tb\nc", XlsxWriter.escape("a\tb\nc"))

        val hostile = "Dropped at \u0000 <script> & \"gate\" \u0007 'side'"
        val book = Workbook(
            listOf(
                Sheet(
                    name = "Trips",
                    columns = listOf(Column("Notes")),
                    rows = listOf(listOf(Cell.text(hostile))),
                )
            )
        )
        val out = ByteArrayOutputStream()
        XlsxWriter.write(book, out)
        val xml = entries(out.toByteArray()).getValue("xl/worksheets/sheet1.xml")
        assertTrue(xml.contains("&lt;script&gt;"))
        assertTrue(!xml.contains("\u0000"))
        // And it still parses as XML.
        javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(xml.byteInputStream())
    }

    @Test
    fun `every part is well-formed xml`() {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        entries(writeDemo()).forEach { (name, body) ->
            if (name.endsWith(".xml") || name.endsWith(".rels")) {
                factory.newDocumentBuilder().parse(body.byteInputStream())
            }
        }
    }

    @Test
    fun `column names run past Z the way spreadsheets do`() {
        assertEquals("A", XlsxWriter.columnName(1))
        assertEquals("Z", XlsxWriter.columnName(26))
        assertEquals("AA", XlsxWriter.columnName(27))
        assertEquals("AB", XlsxWriter.columnName(28))
        assertEquals("AZ", XlsxWriter.columnName(52))
        assertEquals("BA", XlsxWriter.columnName(53))
    }

    // ---- refusing to build a broken file -----------------------------------

    @Test
    fun `a sheet name a spreadsheet cannot open is refused up front`() {
        assertFailsWith<IllegalArgumentException> {
            Sheet(name = "Trips/2026", columns = listOf(Column("a")), rows = emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            Sheet(name = "a".repeat(32), columns = listOf(Column("a")), rows = emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            Workbook(emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            Workbook(
                listOf(
                    Sheet("Trips", listOf(Column("a")), emptyList()),
                    Sheet("trips", listOf(Column("a")), emptyList()),
                )
            )
        }
    }

    @Test
    fun `a row with more cells than columns is refused`() {
        assertFailsWith<IllegalArgumentException> {
            Sheet(
                name = "Trips",
                columns = listOf(Column("only one")),
                rows = listOf(listOf(Cell.text("a"), Cell.text("b"))),
            )
        }
    }

    // ---- the export failing half-way ---------------------------------------

    /** A stream that dies after [workingBytes], like a disk filling up. */
    private class BreakingStream(private val workingBytes: Int) : OutputStream() {
        private var written = 0
        override fun write(b: Int) {
            if (written >= workingBytes) throw IOException("No space left on device")
            written++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            for (index in 0 until len) write(b[off + index].toInt())
        }
    }

    @Test
    fun `a failing destination surfaces the failure instead of a half-written file`() {
        val failure = assertFailsWith<IOException> {
            XlsxWriter.write(LedgerWorkbook.build(ledger()), BreakingStream(workingBytes = 512))
        }
        assertTrue(failure.message!!.contains("No space left on device"))
    }

    @Test
    fun `a destination that fails immediately also surfaces`() {
        assertFailsWith<IOException> {
            XlsxWriter.write(LedgerWorkbook.build(ledger()), BreakingStream(workingBytes = 0))
        }
    }

    @Test
    fun `the writer leaves the caller's stream open to close`() {
        // The app hands in a stream owned by Android's file picker; closing it
        // here would be wrong, and would hide a failure to flush.
        var closed = false
        val watching = object : OutputStream() {
            val sink = ByteArrayOutputStream()
            override fun write(b: Int) = sink.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = sink.write(b, off, len)
            override fun close() {
                closed = true
            }
        }
        XlsxWriter.write(LedgerWorkbook.build(ledger()), watching)
        assertTrue(!closed, "the writer must not close a stream it did not open")
        assertTrue(watching.sink.size() > 2_000)
    }

    @Test
    fun `an empty ledger still exports a valid, openable workbook`() {
        val empty = Ledger.build(trips = emptyList(), zone = DemoData.ZONE)
        val out = ByteArrayOutputStream()
        XlsxWriter.write(LedgerWorkbook.build(empty), out)

        val parts = entries(out.toByteArray())
        assertTrue("xl/workbook.xml" in parts)
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        parts.forEach { (name, body) ->
            if (name.endsWith(".xml") || name.endsWith(".rels")) {
                factory.newDocumentBuilder().parse(body.byteInputStream())
            }
        }
    }
}
