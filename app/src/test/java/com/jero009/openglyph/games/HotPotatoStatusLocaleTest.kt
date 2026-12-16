package com.jero009.openglyph.games

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/** S9 regression: the potato's status must keep a US dot decimal whatever the device locale. */
class HotPotatoStatusLocaleTest {
    @Test fun statusKeepsDotDecimalUnderCommaLocales() {
        val original = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            val p = HotPotato(Random(1))
            p.step(1234, 0f, 0f)
            val s = p.status()
            assertTrue("$s", s.matches(Regex("passes 0 · [0-9]+\\.[0-9] s")))
        } finally {
            Locale.setDefault(original)
        }
    }
}
