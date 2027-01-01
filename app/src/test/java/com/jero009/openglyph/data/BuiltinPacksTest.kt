package com.jero009.openglyph.data

import com.jero009.openglyph.matrix.inCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Built-in pack art (v2.16): every frame non-empty, circle-clipped, and reading as a level -
 *  lit area grows with the bucket; charge fills light bottom-up. Plus the registry append op. */
class BuiltinPacksTest {

    @Test fun volumeArt_isNeverEmpty_andStaysInsideTheCircle() {
        for (pack in BuiltinPacks.volumePackIds) for (b in 0..160 step 10) {
            val f = BuiltinPacks.volumeFrame(pack, b)
            assertTrue("$pack bucket $b empty", f.any { it > 0 })
            for (i in f.indices) if (f[i] > 0) assertTrue("$pack bucket $b pixel $i outside", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun volumeArt_litAreaGrowsWithTheBucket() {
        for (pack in BuiltinPacks.volumePackIds) {
            var prev = -1
            for (b in 0..160 step 10) {
                val lit = BuiltinPacks.volumeFrame(pack, b).count { it > 0 }
                assertTrue("$pack lit $lit at bucket $b after $prev", lit >= prev)
                prev = lit
            }
            assertTrue("$pack never grows", prev > BuiltinPacks.volumeFrame(pack, 0).count { it > 0 })
        }
    }

    @Test fun volumePackIds_areUniqueAndNotTheDefault() {
        assertEquals(BuiltinPacks.volumePackIds.size, BuiltinPacks.volumePackIds.toSet().size)
        assertTrue(Settings.DEFAULT_PACK_ID !in BuiltinPacks.volumePackIds)
        assertEquals(BuiltinPacks.chargePackIds.size, BuiltinPacks.chargePackIds.toSet().size)
        assertTrue(Settings.DEFAULT_PACK_ID !in BuiltinPacks.chargePackIds)
    }

    @Test fun chargeArt_isNeverEmpty_andStaysInsideTheCircle() {
        for (pack in BuiltinPacks.chargePackIds) for (b in 0..100 step 10) {
            val f = BuiltinPacks.chargeFrame(pack, b)
            assertTrue("$pack bucket $b empty", f.any { it > 0 })
            for (i in f.indices) if (f[i] > 0) assertTrue("$pack bucket $b pixel $i outside", inCircle(13, i % 13, i / 13))
        }
    }

    @Test fun chargeArt_fillsBottomUpWithTheBucket() {
        for (pack in BuiltinPacks.chargePackIds) {
            var prevFilled = -1
            for (b in 0..100 step 10) {
                val f = BuiltinPacks.chargeFrame(pack, b)
                val filled = f.count { it == 255 }
                assertTrue("$pack filled $filled at bucket $b after $prevFilled", filled >= prevFilled)
                prevFilled = filled
                assertTrue("$pack bucket $b missing outline", f.any { it == 80 } || b == 100)
            }
            val first = BuiltinPacks.chargeFrame(pack, 0).count { it == 255 }
            assertTrue("$pack starts fully lit", first < prevFilled)
        }
    }

    @Test fun chargeGlyphNames_surviveTheSlotRefRoundTrip() {
        for (pack in BuiltinPacks.chargePackIds) for (b in 0..100 step 10) {
            val name = BuiltinPacks.chargeGlyphName(pack, b)
            assertEquals(name, Settings.sanitizeGlyphName(name))
            assertTrue(name.length <= 24)
        }
    }

    @Test fun appendPacksOp_addsIds_andKeepsExistingOrder() {
        assertEquals("A|A", Settings.appendPacksOp("", listOf("A")))
        val store = Settings.appendPacksOp("Default|Default", listOf("Hearts", "Moon"))
        assertEquals(listOf("Default", "Hearts", "Moon"), Settings.decodePacks(store).map { it.id })
        assertEquals(listOf("Default", "Hearts", "Moon"), Settings.decodePacks(store).map { it.name })
    }

    /** PPM snapshots for visual review (convert with PIL on the PC), one row of 17 buckets per pack. */
    @Test fun dump_everyPackBucketToPpm() {
        val dir = File("build/reports/packs").apply { mkdirs() }
        for (pack in BuiltinPacks.volumePackIds) dump(dir, "volume_$pack", (0..160 step 10).map { BuiltinPacks.volumeFrame(pack, it) })
        for (pack in BuiltinPacks.chargePackIds) dump(dir, "charge_$pack", (0..100 step 10).map { BuiltinPacks.chargeFrame(pack, it) })
    }

    private fun dump(dir: File, name: String, frames: List<IntArray>) {
        val n = 13
        val cols = frames.size
        File(dir, "$name.ppm").writeText(buildString {
            append("P3\n${n * cols} $n\n255\n")
            for (y in 0 until n) {
                for (f in frames) for (x in 0 until n) {
                    val v = f[y * n + x] and 0xFF
                    append("$v $v $v ")
                }
                append("\n")
            }
        })
    }
}
