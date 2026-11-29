package com.driverledger.export

import android.content.Context
import android.net.Uri
import com.driverledger.core.calc.Ledger
import com.driverledger.core.export.LedgerWorkbook
import com.driverledger.core.track.DriveLeg
import com.driverledger.core.export.XlsxWriter
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Writes the workbook to a file the driver picked.
 *
 * The file is chosen through the system picker, so this app never needs
 * storage permission and never writes anywhere the driver did not point at.
 *
 * Failure is reported, never swallowed. A full disk, a card pulled out
 * mid-write or a cancelled save all come back as [Result.Failed] with the
 * reason, because a driver who thinks they have a backup and does not is worse
 * off than one who knows the export failed.
 */
object ExportWriter {

    const val MIME_TYPE =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")

    sealed interface Result {
        data class Written(val bytes: Long, val sheets: Int) : Result
        data class Failed(val message: String, val cause: Throwable?) : Result
    }

    /** The name the picker opens with. */
    fun suggestedFileName(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String =
        "contract-driver-ledger-" + now.atZone(zone).format(FILE_STAMP) + ".xlsx"

    fun write(
        context: Context,
        uri: Uri,
        ledger: Ledger,
        measuredLegs: Map<String, Set<DriveLeg>> = emptyMap(),
    ): Result {
        val workbook = LedgerWorkbook.build(ledger, measuredLegs = measuredLegs)
        return try {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: return Result.Failed(
                    "That file could not be opened for writing. Try a different folder.",
                    null,
                )
            var written = 0L
            stream.use { output ->
                val counting = object : java.io.OutputStream() {
                    override fun write(b: Int) {
                        output.write(b)
                        written++
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        output.write(b, off, len)
                        written += len
                    }

                    override fun flush() = output.flush()
                }
                XlsxWriter.write(workbook, counting)
                counting.flush()
            }
            Result.Written(bytes = written, sheets = workbook.sheets.size)
        } catch (problem: IOException) {
            Result.Failed(
                "The spreadsheet could not be written: ${problem.message ?: "the file system refused"}. " +
                    "Nothing was saved, so try again or pick somewhere else.",
                problem,
            )
        } catch (problem: SecurityException) {
            Result.Failed(
                "This app was not given permission to write that file. Pick the file again.",
                problem,
            )
        }
    }

    /** Reads a CSV the driver chose. */
    fun readText(context: Context, uri: Uri, limitBytes: Int = 8 * 1024 * 1024): ReadResult =
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return ReadResult.Failed("That file could not be opened.")
            stream.use { input ->
                val bytes = input.readNBytes(limitBytes + 1)
                if (bytes.size > limitBytes) {
                    ReadResult.Failed(
                        "That file is larger than ${limitBytes / (1024 * 1024)} MB. " +
                            "Split it up or export a shorter date range.",
                    )
                } else {
                    ReadResult.Read(bytes.toString(Charsets.UTF_8))
                }
            }
        } catch (problem: IOException) {
            ReadResult.Failed("That file could not be read: ${problem.message ?: "unknown reason"}")
        } catch (problem: SecurityException) {
            ReadResult.Failed("This app was not given permission to read that file.")
        }

    sealed interface ReadResult {
        data class Read(val text: String) : ReadResult
        data class Failed(val message: String) : ReadResult
    }
}
