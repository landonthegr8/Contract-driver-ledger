package com.driverledger.ui

/**
 * The steps, in order, grouped under the three headings.
 *
 * In a file of its own, with nothing from Compose in it, for two reasons: a
 * test can then check that every step written in [Strings] is actually shown
 * without loading the UI toolkit, and the screen is left as nothing but
 * layout. A step written and never displayed is the one mistake this could
 * make quietly, since words have no compiler behind them.
 */
object HowToGuide {
    val sections: List<Pair<String, List<Pair<String, String>>>> = listOf(
        Strings.HOWTO_SETUP_HEADING to listOf(
            Strings.HOWTO_1_TITLE to Strings.HOWTO_1_BODY,
            Strings.HOWTO_2_TITLE to Strings.HOWTO_2_BODY,
            Strings.HOWTO_3_TITLE to Strings.HOWTO_3_BODY,
            Strings.HOWTO_4_TITLE to Strings.HOWTO_4_BODY,
        ),
        Strings.HOWTO_SHIFT_HEADING to listOf(
            Strings.HOWTO_5_TITLE to Strings.HOWTO_5_BODY,
            Strings.HOWTO_6_TITLE to Strings.HOWTO_6_BODY,
            Strings.HOWTO_7_TITLE to Strings.HOWTO_7_BODY,
            Strings.HOWTO_8_TITLE to Strings.HOWTO_8_BODY,
            Strings.HOWTO_9_TITLE to Strings.HOWTO_9_BODY,
            Strings.HOWTO_10_TITLE to Strings.HOWTO_10_BODY,
        ),
        Strings.HOWTO_AFTER_HEADING to listOf(
            Strings.HOWTO_11_TITLE to Strings.HOWTO_11_BODY,
            Strings.HOWTO_12_TITLE to Strings.HOWTO_12_BODY,
        ),
    )
}
