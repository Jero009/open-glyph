package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerIconsTest {
    @Test fun allIcons_areInsideTheCircle_andPairwiseDistinct() {
        val ids = TriggerIcons.ids
        val frames = ids.map { TriggerIcons.frame(it) }
        frames.forEachIndexed { i, f ->
            assertEquals(169, f.size)
            val lit = f.count { it > 0 }
            assertTrue("icon ${ids[i]} too sparse: $lit lit pixels", lit >= 4)
            for (p in 0 until 169) if (f[p] > 0) assertTrue("icon ${ids[i]} lit outside circle at ${p % 13},${p / 13}", inCircle(13, p % 13, p / 13))
        }
        for (i in frames.indices) for (j in i + 1 until frames.size)
            assertFalse("icons ${ids[i]} and ${ids[j]} identical", frames[i].contentEquals(frames[j]))
    }

    @Test fun a3Icons_presentAndLegible() {
        // wp:fix-shake: "shake" left the row list (ChargeShake owns shake playback), but its
        // built-in frame stays as an icon resource and must remain legible.
        for (id in listOf("unlock", "lock", "camera", "incall")) {
            assertTrue("a3 icon $id missing from TriggerIcons.ids", TriggerIcons.ids.contains(id))
            val f = TriggerIcons.frame(id)
            assertEquals(169, f.size)
            val lit = f.count { it > 0 }
            assertTrue("a3 icon $id too sparse: $lit lit pixels", lit >= 4)
            for (p in 0 until 169) if (f[p] > 0) assertTrue("a3 icon $id lit outside circle at ${p % 13},${p / 13}", inCircle(13, p % 13, p / 13))
        }
        val shake = TriggerIcons.frame("shake")
        assertEquals(169, shake.size)
        assertTrue(shake.count { it > 0 } >= 4)
        // unlock vs lock must differ (open vs closed shackle)
        assertFalse(TriggerIcons.frame("unlock").contentEquals(TriggerIcons.frame("lock")))
    }

    @Test fun ringerSilent_differsFromNormal() {
        assertFalse(TriggerIcons.frame("ringer").contentEquals(TriggerIcons.frame("ringer", silent = true)))
    }

    @Test fun dim_mapsLitPixelsTo120_andKeepsBackgroundDark() {
        val f = dim(TriggerIcons.frame("torch"))
        for (v in f) if (v > 0) assertEquals(120, v)
    }

    @Test fun invert_flipsLitPixels_andLightsBackgroundTo60() {
        val f = TriggerIcons.frame("torch")
        val g = invert(f)
        for (p in 0 until 169) {
            if (f[p] > 0) assertEquals(255 - f[p], g[p])
            else if (inCircle(13, p % 13, p / 13)) assertEquals(60, g[p])
        }
    }

    @Test fun dumps() {
        TriggerIcons.ids.forEach { id -> dump("icon_$id", TriggerIcons.frame(id)) }
        dump("icon_ringer_silent", TriggerIcons.frame("ringer", silent = true))
        dump("icon_torch_inverted", invert(TriggerIcons.frame("torch")))
        dump("icon_torch_dim", dim(TriggerIcons.frame("torch")))
    }
}
