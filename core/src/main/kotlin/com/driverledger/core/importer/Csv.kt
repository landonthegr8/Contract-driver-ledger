package com.driverledger.core.importer

/**
 * A comma-separated-values reader that follows RFC 4180.
 *
 * Written out rather than pulled in because the rules are short and the
 * failure modes of a careless split-on-comma are not: an address with a comma
 * in it, a note containing a line break, a file saved by a spreadsheet with a
 * byte-order mark at the front. Each of those silently corrupts a naive
 * reader, and this is reading a driver's income.
 *
 * Handles: quoted fields, commas and line breaks inside quotes, doubled
 * quotes as an escape, CRLF or LF line endings, a leading byte-order mark, and
 * a final line with no terminator.
 */
object Csv {

    private const val BOM = '﻿'

    /** A parsed row, with the line it came from for error messages. */
    data class Row(val lineNumber: Int, val fields: List<String>)

    /** The file could not be read as CSV at all. */
    class MalformedCsv(message: String) : Exception(message)

    /**
     * Splits [text] into rows.
     *
     * @throws MalformedCsv when a quoted field is never closed, which means
     *   the file is truncated or is not CSV.
     */
    @Throws(MalformedCsv::class)
    fun parse(text: String, delimiter: Char = ','): List<Row> {
        require(delimiter != '"' && delimiter != '\n' && delimiter != '\r') {
            "A delimiter cannot be a quote or a line break"
        }
        val rows = mutableListOf<Row>()
        val field = StringBuilder()
        var fields = mutableListOf<String>()
        var index = 0
        var line = 1
        var rowStartLine = 1
        var inQuotes = false
        var rowHasContent = false

        val source = if (text.isNotEmpty() && text[0] == BOM) text.substring(1) else text

        fun endField() {
            fields.add(field.toString())
            field.clear()
        }

        fun endRow() {
            endField()
            // A line that is completely empty is skipped rather than imported
            // as a row of one blank field.
            if (rowHasContent || fields.size > 1) {
                rows.add(Row(rowStartLine, fields.toList()))
            }
            fields = mutableListOf()
            rowHasContent = false
            rowStartLine = line
        }

        while (index < source.length) {
            val character = source[index]
            when {
                inQuotes -> when {
                    character == '"' && index + 1 < source.length && source[index + 1] == '"' -> {
                        field.append('"')
                        index++
                    }
                    character == '"' -> inQuotes = false
                    else -> {
                        if (character == '\n') line++
                        field.append(character)
                    }
                }

                character == '"' -> {
                    inQuotes = true
                    rowHasContent = true
                }

                character == delimiter -> endField()

                character == '\r' -> {
                    // Swallow a following \n so CRLF counts as one break.
                    if (index + 1 < source.length && source[index + 1] == '\n') index++
                    line++
                    endRow()
                }

                character == '\n' -> {
                    line++
                    endRow()
                }

                else -> {
                    if (!character.isWhitespace()) rowHasContent = true
                    field.append(character)
                }
            }
            index++
        }

        if (inQuotes) {
            throw MalformedCsv(
                "The file ends in the middle of a quoted value, which usually means it was " +
                    "truncated. Nothing has been imported."
            )
        }
        if (field.isNotEmpty() || fields.isNotEmpty() || rowHasContent) {
            endRow()
        }
        return rows
    }

    /** Escapes one value for writing. */
    fun escape(value: String, delimiter: Char = ','): String {
        val needsQuotes = value.any {
            it == delimiter || it == '"' || it == '\n' || it == '\r'
        }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    /** Joins fields into one CSV line. */
    fun line(fields: List<String>, delimiter: Char = ','): String =
        fields.joinToString(delimiter.toString()) { escape(it, delimiter) }
}
