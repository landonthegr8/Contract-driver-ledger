package com.driverledger.core.validation

/**
 * Guards the one free-text field in Contract Driver Ledger that a driver might be
 * tempted to put a card number in.
 *
 * The app records *how* fuel was paid for, because a driver reconciling a
 * statement needs to know which card a fill-up landed on. It records that as a
 * label the driver chooses — "Fuel card", "Visa ...4821", "Cash" — and never
 * as a payment instrument. There is no card field, no expiry, no CVV, no
 * tokenisation and no payment processing anywhere in this application.
 *
 * Because a label is free text, this check refuses labels that look like a
 * real card number, so that a full number cannot end up in the database or in
 * an exported spreadsheet by accident. Refusing is deliberately noisy: the
 * driver is told what is wrong and asked for the last four digits instead.
 */
object PaymentLabel {

    const val MAX_LENGTH: Int = 40

    /** The shortest run of digits that could be a card number (an old 13-digit Visa). */
    private const val CARD_DIGIT_RUN: Int = 13

    /** A run this long is refused when it also passes the Luhn checksum. */
    private const val LUHN_DIGIT_RUN: Int = 12

    sealed interface Result {
        /** The label is acceptable. [value] is the cleaned-up text to store. */
        data class Ok(val value: String) : Result

        /** The label is refused. [message] is written for the driver to read. */
        data class Rejected(val message: String) : Result
    }

    /**
     * Checks and cleans a payment-method label.
     *
     * A null or blank label is fine — the field is optional — and comes back as
     * `Ok(null-equivalent)` in the form of an empty string, which callers store
     * as null.
     */
    fun check(raw: String?): Result {
        if (raw == null) return Result.Ok("")
        val cleaned = raw
            .filter { it == ' ' || !it.isISOControl() }
            .trim()
            .replace(Regex("\\s{2,}"), " ")

        if (cleaned.isEmpty()) return Result.Ok("")

        if (cleaned.length > MAX_LENGTH) {
            return Result.Rejected(
                "Keep the payment label to $MAX_LENGTH characters or fewer."
            )
        }

        for (run in digitRuns(cleaned)) {
            if (run.length >= CARD_DIGIT_RUN) {
                return Result.Rejected(CARD_MESSAGE)
            }
            if (run.length >= LUHN_DIGIT_RUN && passesLuhn(run)) {
                return Result.Rejected(CARD_MESSAGE)
            }
        }
        return Result.Ok(cleaned)
    }

    /** Convenience wrapper: the cleaned label, or null when it was blank. */
    fun cleanOrThrow(raw: String?): String? = when (val result = check(raw)) {
        is Result.Ok -> result.value.ifEmpty { null }
        is Result.Rejected -> throw IllegalArgumentException(result.message)
    }

    const val CARD_MESSAGE: String =
        "That looks like a full card number. Contract Driver Ledger does not store card " +
            "numbers. Use a name you will recognise instead, such as " +
            "\"Visa ...4821\" or \"Fuel card\"."

    /**
     * Every run of consecutive digits, after removing the spaces and dashes
     * people use to group card numbers. "4111-1111 1111 1111" is one run of
     * sixteen digits, not four runs of four.
     */
    private fun digitRuns(text: String): List<String> {
        val joined = StringBuilder()
        val runs = mutableListOf<String>()
        for (character in text) {
            when {
                character.isDigit() -> joined.append(character)
                character == ' ' || character == '-' || character == '.' -> Unit
                else -> {
                    if (joined.isNotEmpty()) {
                        runs.add(joined.toString())
                        joined.clear()
                    }
                }
            }
        }
        if (joined.isNotEmpty()) runs.add(joined.toString())
        return runs
    }

    /** The checksum every real payment card number satisfies. */
    private fun passesLuhn(digits: String): Boolean {
        if (digits.length < 2) return false
        var sum = 0
        var double = false
        for (index in digits.lastIndex downTo 0) {
            var value = digits[index] - '0'
            if (double) {
                value *= 2
                if (value > 9) value -= 9
            }
            sum += value
            double = !double
        }
        return sum % 10 == 0
    }
}
