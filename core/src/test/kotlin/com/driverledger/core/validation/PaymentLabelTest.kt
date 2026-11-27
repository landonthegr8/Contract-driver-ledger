package com.driverledger.core.validation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaymentLabelTest {

    private fun ok(raw: String?): String =
        (PaymentLabel.check(raw) as PaymentLabel.Result.Ok).value

    private fun rejected(raw: String?): String =
        (PaymentLabel.check(raw) as PaymentLabel.Result.Rejected).message

    @Test
    fun `accepts the labels a driver would actually use`() {
        assertEquals("Visa ...4821", ok("Visa ...4821"))
        assertEquals("Fuel card", ok("Fuel card"))
        assertEquals("Cash", ok("  Cash  "))
        assertEquals("Amex 1005", ok("Amex 1005"))
        assertEquals("Debit (joint account)", ok("Debit (joint account)"))
        assertEquals("Costco card 4821", ok("Costco  card   4821"))
    }

    @Test
    fun `an empty label is fine because the field is optional`() {
        assertEquals("", ok(null))
        assertEquals("", ok(""))
        assertEquals("", ok("   "))
        assertNull(PaymentLabel.cleanOrThrow(null))
        assertNull(PaymentLabel.cleanOrThrow("  "))
    }

    @Test
    fun `refuses a full card number however it is spaced`() {
        // Luhn-valid test numbers that are not issued to anyone.
        listOf(
            "4111111111111111",
            "4111 1111 1111 1111",
            "4111-1111-1111-1111",
            "Visa 4111111111111111",
            "5500005555555559",
            "378282246310005",
            "3530111333300000",
            "6011000990139424",
        ).forEach { card ->
            val message = rejected(card)
            assertTrue(
                message.contains("does not store card numbers"),
                "expected a card-number refusal for \"$card\", got: $message",
            )
        }
    }

    @Test
    fun `refuses a long digit run even when the checksum fails`() {
        // A mistyped card is still a card number, and still must not be stored.
        assertTrue(rejected("4111111111111112").contains("card number"))
        assertTrue(rejected("1234567890123").contains("card number"))
    }

    @Test
    fun `allows the last four digits, which is the whole point`() {
        assertEquals("...4821", ok("...4821"))
        assertEquals("x4821", ok("x4821"))
        assertEquals("Visa ending 4821", ok("Visa ending 4821"))
    }

    @Test
    fun `refuses an over-long label`() {
        val long = "a".repeat(PaymentLabel.MAX_LENGTH + 1)
        assertTrue(rejected(long).contains(PaymentLabel.MAX_LENGTH.toString()))
    }

    @Test
    fun `strips control characters rather than storing them`() {
        assertEquals("Fuel card", ok("Fuel\u0000 card\u0007"))
    }

    @Test
    fun `throwing helper carries the driver-facing message`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            PaymentLabel.cleanOrThrow("4111 1111 1111 1111")
        }
        assertTrue(failure.message!!.contains("Visa ...4821"))
    }
}
