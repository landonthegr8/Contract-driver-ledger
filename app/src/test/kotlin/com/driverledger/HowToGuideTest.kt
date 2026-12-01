package com.driverledger

import com.driverledger.core.model.DeliveryService
import com.driverledger.ui.HowToGuide
import com.driverledger.ui.Strings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The step-by-step guide, checked against itself.
 *
 * Words are the one part of this app with no compiler behind them. A
 * thirteenth step added to [Strings] and left out of the screen's list would
 * break nothing, show nowhere, and look finished in the diff. So: every
 * `HOWTO_` string that reads like a step has to be on screen, the numbers
 * have to run without a gap, and the two sentences this app is not allowed to
 * soften have to still be there.
 */
class HowToGuideTest {

    private val strings: Map<String, String> = Strings::class.java.declaredFields
        .filter { it.type == String::class.java }
        .associate { field ->
            field.isAccessible = true
            field.name to (field.get(null) as String)
        }

    private val shownTitles = HowToGuide.sections.flatMap { (_, steps) -> steps.map { it.first } }
    private val shownBodies = HowToGuide.sections.flatMap { (_, steps) -> steps.map { it.second } }

    @Test
    fun `every step written down is a step somebody can read`() {
        val written = strings
            .filterKeys { it.matches(Regex("HOWTO_\\d+_TITLE")) }
            .values
        assertTrue("no steps found at all — the test is wrong, not the app", written.isNotEmpty())
        val missing = written.filterNot { it in shownTitles }
        assertEquals("steps written but never shown: $missing", emptyList<String>(), missing)

        val bodies = strings.filterKeys { it.matches(Regex("HOWTO_\\d+_BODY")) }.values
        assertEquals(
            "every step needs exactly one body",
            written.size,
            bodies.count { it in shownBodies },
        )
    }

    @Test
    fun `the numbers run from one with no gaps`() {
        val numbers = strings.keys
            .mapNotNull { Regex("HOWTO_(\\d+)_TITLE").find(it)?.groupValues?.get(1)?.toInt() }
            .sorted()
        assertEquals((1..numbers.size).toList(), numbers)

        // And they are shown in that order, which is the whole point of the
        // screen: a reference can be alphabetical, a walk-through cannot.
        shownTitles.forEachIndexed { index, title ->
            assertTrue(
                "step ${index + 1} on screen reads \"$title\"",
                title.startsWith("${index + 1}. "),
            )
        }
    }

    @Test
    fun `nothing is a placeholder`() {
        HowToGuide.sections.forEach { (heading, steps) ->
            assertTrue("a heading is missing", heading.isNotBlank())
            steps.forEach { (title, body) ->
                assertTrue("a step has no title", title.isNotBlank())
                assertTrue(
                    "\"$title\" has a body too short to be an instruction",
                    body.length > 80,
                )
            }
        }
        assertTrue(Strings.HOWTO_WONT_BODY.length > 80)
        assertTrue(Strings.HOWTO_INTRO.isNotBlank())
    }

    @Test
    fun `the guide still tells the truth about the measuring`() {
        // Deliberately brittle. This app read forty per cent over on a real
        // drive while its own help text promised it measured short, and the
        // instruction to check it against an odometer is the only thing that
        // found that out. If the fix is ever proven on the road, somebody can
        // change this test on purpose; nobody should be able to soften the
        // warning by accident.
        assertTrue(
            "step four must still tell the driver to check against the odometer",
            Strings.HOWTO_4_BODY.contains("odometer"),
        )
        assertTrue(
            "and must still say what happened, not just that checking is wise",
            Strings.HOWTO_4_BODY.contains("40%"),
        )
    }

    @Test
    fun `the guide counts the platforms correctly`() {
        // Step three tells the driver how long the list will be. That is a
        // number in prose with nothing holding it to the list it describes,
        // so hold it here: a twelfth platform should fail this test rather
        // than quietly make the guide wrong.
        val words = mapOf(
            9 to "nine", 10 to "ten", 11 to "eleven", 12 to "twelve",
            13 to "thirteen", 14 to "fourteen", 15 to "fifteen",
        )
        val count = DeliveryService.BUILT_IN_NAMES.size
        val word = words[count]
        assertTrue(
            "there are now $count built-in platforms and this test has no word for it",
            word != null,
        )
        assertTrue(
            "step three says \"${Strings.HOWTO_3_BODY.take(60)}...\" but there are " +
                "$count built-in platforms, so it should say \"$word\"",
            Strings.HOWTO_3_BODY.contains("ships with $word"),
        )
    }

    @Test
    fun `the guide does not promise an integration`() {
        // The standing rule, in the place most likely to break it: a guide is
        // where somebody writes "connect your accounts" without thinking.
        val forbidden = listOf("sync", "connect your", "automatically import", "link your account")
        val offenders = (shownBodies + Strings.HOWTO_WONT_BODY + Strings.HOWTO_INTRO)
            .flatMap { body -> forbidden.filter { body.lowercase().contains(it) } }
        assertEquals(
            "the guide may not suggest the app talks to a platform: $offenders",
            emptyList<String>(),
            offenders,
        )
    }
}
