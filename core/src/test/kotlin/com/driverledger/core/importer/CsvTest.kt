package com.driverledger.core.importer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CsvTest {

    @Test
    fun `reads a plain file`() {
        val rows = Csv.parse("a,b,c\n1,2,3\n")
        assertEquals(2, rows.size)
        assertEquals(listOf("a", "b", "c"), rows[0].fields)
        assertEquals(listOf("1", "2", "3"), rows[1].fields)
    }

    @Test
    fun `a final line without a newline is still read`() {
        val rows = Csv.parse("a,b\n1,2")
        assertEquals(2, rows.size)
        assertEquals(listOf("1", "2"), rows[1].fields)
    }

    @Test
    fun `handles the line endings every platform produces`() {
        listOf("a,b\r\n1,2\r\n", "a,b\n1,2\n", "a,b\r1,2\r").forEach { text ->
            val rows = Csv.parse(text)
            assertEquals(2, rows.size, "failed on ${text.replace("\r", "\\r").replace("\n", "\\n")}")
            assertEquals(listOf("1", "2"), rows[1].fields)
        }
    }

    @Test
    fun `a comma inside quotes is part of the value, not a separator`() {
        val rows = Csv.parse("""name,note
"Smith, J","dropped at side door, left of gate"
""")
        assertEquals(listOf("Smith, J", "dropped at side door, left of gate"), rows[1].fields)
    }

    @Test
    fun `a line break inside quotes stays inside the value`() {
        val rows = Csv.parse("note\n\"line one\nline two\"\n")
        assertEquals(2, rows.size)
        assertEquals("line one\nline two", rows[1].fields.single())
    }

    @Test
    fun `a doubled quote is one quote`() {
        val rows = Csv.parse("note\n\"he said \"\"leave it\"\"\"\n")
        assertEquals("""he said "leave it"""", rows[1].fields.single())
    }

    @Test
    fun `a byte order mark does not become part of the first heading`() {
        val rows = Csv.parse("\uFEFFservice,pay\nDoorDash,8.00\n")
        assertEquals("service", rows[0].fields.first())
    }

    @Test
    fun `empty fields are kept so the columns still line up`() {
        val rows = Csv.parse("a,b,c\n1,,3\n")
        assertEquals(listOf("1", "", "3"), rows[1].fields)
    }

    @Test
    fun `completely blank lines are skipped, not imported as empty rows`() {
        val rows = Csv.parse("a,b\n\n1,2\n\n\n")
        assertEquals(2, rows.size)
    }

    @Test
    fun `line numbers point at the row a person would see`() {
        val rows = Csv.parse("h\na\nb\nc\n")
        assertEquals(listOf(1, 2, 3, 4), rows.map { it.lineNumber })
    }

    @Test
    fun `line numbers survive a value containing line breaks`() {
        val rows = Csv.parse("h\n\"two\nlines\"\nafter\n")
        assertEquals(3, rows.size)
        // The row after a two-line value is on line 4, not line 3.
        assertEquals(4, rows[2].lineNumber)
    }

    @Test
    fun `an unterminated quote is refused rather than half-read`() {
        val failure = assertFailsWith<Csv.MalformedCsv> {
            Csv.parse("a,b\n\"never closed,2\n")
        }
        assertTrue(failure.message!!.contains("Nothing has been imported"))
    }

    @Test
    fun `reads tab separated files too`() {
        val rows = Csv.parse("a\tb\n1\t2\n", delimiter = '\t')
        assertEquals(listOf("1", "2"), rows[1].fields)
    }

    @Test
    fun `an empty file reads as no rows`() {
        assertEquals(emptyList(), Csv.parse(""))
    }

    @Test
    fun `writing then reading gives back exactly what went in`() {
        val awkward = listOf(
            "plain",
            "with, comma",
            "with \"quotes\"",
            "with\nnewline",
            "",
            "  padded  ",
        )
        val text = "h1,h2,h3,h4,h5,h6\n" + Csv.line(awkward) + "\n"
        assertEquals(awkward, Csv.parse(text)[1].fields)
    }
}
