package com.driverledger.core.export

import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a real `.xlsx` workbook using nothing but the Java standard library.
 *
 * An `.xlsx` file is a ZIP archive of XML parts, which `java.util.zip` and a
 * string builder can produce exactly. That matters more here than it might
 * elsewhere: the alternative is a spreadsheet library of several megabytes,
 * and this application has to install and run on the cheap, nearly-full phone
 * of someone who drives for a living. Nothing is pulled in, nothing can go
 * stale, and the output is a file Excel, LibreOffice, Numbers and Google
 * Sheets all open directly.
 *
 * Strings are written inline rather than through a shared-strings table. That
 * makes the file slightly larger and the writer very much simpler, and it
 * removes a whole class of index-mismatch corruption.
 *
 * The writer never swallows a failure. If the stream it is given breaks
 * part-way — a full disk, a removed SD card, a cancelled save — the
 * [IOException] travels straight out to the caller, which is what lets the app
 * tell the driver that the export did not happen instead of leaving a
 * half-written file looking like a backup.
 */
object XlsxWriter {

    /**
     * Writes [workbook] to [output].
     *
     * The stream is flushed but deliberately **not** closed: whoever opened it
     * closes it, which on Android means the content resolver that owns the
     * file the driver picked.
     *
     * @throws IOException if the stream cannot be written to.
     */
    @Throws(IOException::class)
    fun write(workbook: Workbook, output: OutputStream) {
        val zip = ZipOutputStream(BufferedOutputStream(output))
        // No try-with-resources on purpose: closing the ZipOutputStream would
        // close the caller's stream too.
        putEntry(zip, "[Content_Types].xml", contentTypes(workbook))
        putEntry(zip, "_rels/.rels", rootRelationships())
        putEntry(zip, "docProps/app.xml", appProperties())
        putEntry(zip, "docProps/core.xml", coreProperties())
        putEntry(zip, "xl/workbook.xml", workbookPart(workbook))
        putEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelationships(workbook))
        putEntry(zip, "xl/styles.xml", stylesPart())
        workbook.sheets.forEachIndexed { index, sheet ->
            putEntry(zip, "xl/worksheets/sheet${index + 1}.xml", sheetPart(sheet))
        }
        zip.finish()
        zip.flush()
    }

    // ---- parts --------------------------------------------------------------

    /**
     * A fixed timestamp for every archive entry.
     *
     * Left to itself, `ZipEntry` stamps each part with the current time, which
     * would make two exports of identical records differ byte for byte. Fixing
     * it makes the output reproducible: the same records always produce the
     * same file, so a checksum means something, the committed sample export
     * can be checked for drift in CI, and a driver can tell whether two
     * exports actually differ. The date is arbitrary and internal to the
     * archive; it is not the file's own modification time.
     */
    private val FIXED_ENTRY_TIME: Long =
        java.time.LocalDateTime.of(2026, 1, 1, 0, 0, 0)
            .toInstant(java.time.ZoneOffset.UTC)
            .toEpochMilli()

    private fun putEntry(zip: ZipOutputStream, name: String, body: String) {
        val entry = ZipEntry(name)
        entry.time = FIXED_ENTRY_TIME
        zip.putNextEntry(entry)
        zip.write(body.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private const val HEADER = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""

    private const val MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    private fun contentTypes(workbook: Workbook): String = buildString {
        append(HEADER)
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append(
            """<Override PartName="/xl/workbook.xml" """ +
                """ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>"""
        )
        append(
            """<Override PartName="/xl/styles.xml" """ +
                """ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>"""
        )
        workbook.sheets.indices.forEach { index ->
            append(
                """<Override PartName="/xl/worksheets/sheet${index + 1}.xml" """ +
                    """ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            )
        }
        append(
            """<Override PartName="/docProps/core.xml" """ +
                """ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>"""
        )
        append(
            """<Override PartName="/docProps/app.xml" """ +
                """ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>"""
        )
        append("</Types>")
    }

    private fun rootRelationships(): String =
        HEADER +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="$REL_NS/officeDocument" Target="xl/workbook.xml"/>""" +
            """<Relationship Id="rId2" Type="$REL_NS/metadata/core-properties" Target="docProps/core.xml"/>""" +
            """<Relationship Id="rId3" Type="$REL_NS/extended-properties" Target="docProps/app.xml"/>""" +
            """</Relationships>"""

    private fun appProperties(): String =
        HEADER +
            """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" """ +
            """xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""" +
            """<Application>Contract Driver Ledger</Application></Properties>"""

    private fun coreProperties(): String =
        HEADER +
            """<cp:coreProperties """ +
            """xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" """ +
            """xmlns:dc="http://purl.org/dc/elements/1.1/" """ +
            """xmlns:dcterms="http://purl.org/dc/terms/" """ +
            """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
            """<dc:title>Contract Driver Ledger export</dc:title>""" +
            """<dc:creator>Contract Driver Ledger</dc:creator>""" +
            """</cp:coreProperties>"""

    private fun workbookPart(workbook: Workbook): String = buildString {
        append(HEADER)
        append("""<workbook xmlns="$MAIN_NS" xmlns:r="$REL_NS"><sheets>""")
        workbook.sheets.forEachIndexed { index, sheet ->
            val id = index + 1
            append(
                """<sheet name="${escape(sheet.name)}" sheetId="$id" r:id="rId$id"/>"""
            )
        }
        append("</sheets></workbook>")
    }

    private fun workbookRelationships(workbook: Workbook): String = buildString {
        append(HEADER)
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        workbook.sheets.indices.forEach { index ->
            val id = index + 1
            append(
                """<Relationship Id="rId$id" Type="$REL_NS/worksheet" """ +
                    """Target="worksheets/sheet$id.xml"/>"""
            )
        }
        append(
            """<Relationship Id="rId${workbook.sheets.size + 1}" """ +
                """Type="$REL_NS/styles" Target="styles.xml"/>"""
        )
        append("</Relationships>")
    }

    /**
     * Number formats and the one bold font used for headings.
     *
     * Custom format ids start at 164, which is where the spreadsheet formats
     * reserved by the file format end.
     */
    private fun stylesPart(): String = buildString {
        append(HEADER)
        append("""<styleSheet xmlns="$MAIN_NS">""")
        append("""<numFmts count="7">""")
        append("""<numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0.00"/>""")
        append("""<numFmt numFmtId="165" formatCode="#,##0.000"/>""")
        append("""<numFmt numFmtId="166" formatCode="yyyy\-mm\-dd hh:mm"/>""")
        append("""<numFmt numFmtId="167" formatCode="0.0%"/>""")
        append("""<numFmt numFmtId="168" formatCode="&quot;$&quot;#,##0.0000"/>""")
        append("""<numFmt numFmtId="169" formatCode="yyyy\-mm\-dd"/>""")
        append("""<numFmt numFmtId="170" formatCode="&quot;$&quot;#,##0.000"/>""")
        append("""</numFmts>""")
        append("""<fonts count="2">""")
        append("""<font><sz val="11"/><name val="Calibri"/></font>""")
        append("""<font><b/><sz val="11"/><name val="Calibri"/></font>""")
        append("""</fonts>""")
        append("""<fills count="2"><fill><patternFill patternType="none"/></fill>""")
        append("""<fill><patternFill patternType="gray125"/></fill></fills>""")
        append("""<borders count="1"><border/></borders>""")
        append("""<cellStyleXfs count="1"><xf numFmtId="0" fontId="0"/></cellStyleXfs>""")
        // The order here defines the style indices used by styleIndex().
        append("""<cellXfs count="12">""")
        append("""<xf numFmtId="0" fontId="0" xfId="0"/>""")                                  // 0 general
        append("""<xf numFmtId="49" fontId="0" xfId="0" applyNumberFormat="1"/>""")           // 1 text
        append("""<xf numFmtId="164" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 2 money
        append("""<xf numFmtId="165" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 3 miles
        append("""<xf numFmtId="165" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 4 gallons
        append("""<xf numFmtId="168" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 5 rate/mile
        append("""<xf numFmtId="170" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 6 rate/gallon
        append("""<xf numFmtId="166" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 7 datetime
        append("""<xf numFmtId="169" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 8 date
        append("""<xf numFmtId="167" fontId="0" xfId="0" applyNumberFormat="1"/>""")          // 9 percent
        append("""<xf numFmtId="1" fontId="0" xfId="0" applyNumberFormat="1"/>""")            // 10 integer
        append("""<xf numFmtId="0" fontId="1" xfId="0" applyFont="1"/>""")                    // 11 header
        append("""</cellXfs>""")
        append("""<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""")
        append("""</styleSheet>""")
    }

    private fun styleIndex(style: CellStyle): Int = when (style) {
        CellStyle.GENERAL -> 0
        CellStyle.TEXT -> 1
        CellStyle.MONEY -> 2
        CellStyle.MILES -> 3
        CellStyle.GALLONS -> 4
        CellStyle.RATE_PER_MILE -> 5
        CellStyle.RATE_PER_GALLON -> 6
        CellStyle.DATE_TIME -> 7
        CellStyle.DATE -> 8
        CellStyle.PERCENT -> 9
        CellStyle.INTEGER -> 10
        CellStyle.DECIMAL_3 -> 3
        CellStyle.HEADER -> 11
    }

    private fun sheetPart(sheet: Sheet): String = buildString {
        val lastColumn = columnName(sheet.columns.size)
        append(HEADER)
        append("""<worksheet xmlns="$MAIN_NS">""")
        if (sheet.freezeHeader) {
            append("""<sheetViews><sheetView workbookViewId="0">""")
            append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
        }
        append("""<sheetFormatPr defaultRowHeight="15"/>""")
        if (sheet.columns.isNotEmpty()) {
            append("<cols>")
            sheet.columns.forEachIndexed { index, column ->
                val position = index + 1
                append(
                    """<col min="$position" max="$position" width="${column.width}" customWidth="1"/>"""
                )
            }
            append("</cols>")
        }
        append("<sheetData>")
        // Heading row.
        append("""<row r="1">""")
        sheet.columns.forEachIndexed { index, column ->
            append(cellXml(columnName(index + 1), 1, Cell.Text(column.title, CellStyle.HEADER)))
        }
        append("</row>")
        // Body rows.
        sheet.rows.forEachIndexed { rowIndex, row ->
            val rowNumber = rowIndex + 2
            append("""<row r="$rowNumber">""")
            row.forEachIndexed { columnIndex, cell ->
                if (cell !is Cell.Blank) {
                    append(cellXml(columnName(columnIndex + 1), rowNumber, cell))
                }
            }
            append("</row>")
        }
        append("</sheetData>")
        if (sheet.autoFilter && sheet.columns.isNotEmpty()) {
            append("""<autoFilter ref="A1:$lastColumn${sheet.rows.size + 1}"/>""")
        }
        append("</worksheet>")
    }

    private fun cellXml(column: String, row: Int, cell: Cell): String {
        val reference = "$column$row"
        val style = styleIndex(cell.style)
        val styleAttribute = if (style == 0) "" else """ s="$style""""
        return when (cell) {
            is Cell.Blank -> ""
            is Cell.Text ->
                """<c r="$reference"$styleAttribute t="inlineStr"><is><t xml:space="preserve">""" +
                    escape(cell.value) + """</t></is></c>"""
            is Cell.Flag ->
                """<c r="$reference"$styleAttribute t="inlineStr"><is><t>""" +
                    (if (cell.value) "Yes" else "No") + """</t></is></c>"""
            is Cell.Number ->
                """<c r="$reference"$styleAttribute><v>${cell.value.toPlainString()}</v></c>"""
            is Cell.DateTime ->
                """<c r="$reference"$styleAttribute><v>${serial(cell.value).toPlainString()}</v></c>"""
        }
    }

    /**
     * The spreadsheet serial number for a date and time.
     *
     * Spreadsheets count days from 1899-12-30 because of a deliberate
     * off-by-one that keeps them compatible with a 1980s bug: 1900 is treated
     * as a leap year. Every date this application records is modern, so
     * counting from 1899-12-30 is exactly right and no correction is needed.
     */
    internal fun serial(moment: LocalDateTime): BigDecimal {
        val days = ChronoUnit.DAYS.between(EPOCH, moment.toLocalDate())
        val secondsIntoDay = moment.toLocalTime().toSecondOfDay()
        val fraction = BigDecimal.valueOf(secondsIntoDay.toLong())
            .divide(SECONDS_PER_DAY, 10, java.math.RoundingMode.HALF_UP)
        return BigDecimal.valueOf(days).add(fraction).stripTrailingZeros()
    }

    private val EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private val SECONDS_PER_DAY: BigDecimal = BigDecimal.valueOf(86_400L)

    /** 1 becomes "A", 27 becomes "AA". */
    internal fun columnName(position: Int): String {
        require(position >= 1) { "Column positions start at 1" }
        var remaining = position
        val name = StringBuilder()
        while (remaining > 0) {
            val index = (remaining - 1) % 26
            name.insert(0, ('A' + index))
            remaining = (remaining - 1) / 26
        }
        return name.toString()
    }

    /**
     * Escapes text for XML and drops the characters XML cannot carry at all.
     *
     * A driver's note can contain anything a phone keyboard produces, and a
     * stray control character in one note must not make a whole workbook
     * unopenable.
     */
    internal fun escape(value: String): String {
        val out = StringBuilder(value.length + 16)
        for (character in value) {
            when {
                character == '&' -> out.append("&amp;")
                character == '<' -> out.append("&lt;")
                character == '>' -> out.append("&gt;")
                character == '"' -> out.append("&quot;")
                character == '\'' -> out.append("&apos;")
                character == '\t' || character == '\n' || character == '\r' -> out.append(character)
                character.code < 0x20 -> Unit
                character.code in 0xD800..0xDFFF -> Unit
                character.code == 0xFFFE || character.code == 0xFFFF -> Unit
                else -> out.append(character)
            }
        }
        return out.toString()
    }
}
