package com.jero009.openglyph.matrix

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Regenerates the toy's preview drawable from the real frame. Run after changing the clock design. */
class PreviewGen {
    @Test fun aodClockPreview_matchesTheFrame() {
        val f = clockTwoLine(13, 10, 10)
        val dots = buildString {
            for (y in 0 until 13) for (x in 0 until 13) if (f[y * 13 + x] > 0)
                append("M${x + 0.5},${y + 0.5} m-0.42,0 a0.42,0.42 0 1,0 0.84,0 a0.42,0.42 0 1,0 -0.84,0 ")
        }
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="13dp" android:height="13dp" android:viewportWidth="13" android:viewportHeight="13">
                <path android:fillColor="#000000" android:pathData="M0,0h13v13h-13z"/>
                <path android:fillColor="#FFFFFF" android:pathData="$dots"/>
            </vector>
        """.trimIndent() + "\n"
        val out = File("src/main/res/drawable/aod_clock_preview.xml")
        out.parentFile.mkdirs()
        if (!out.exists() || out.readText() != xml) { out.writeText(xml); println("wrote ${out.path}") }
        assertEquals(40, dots.split("M").size - 1)   // 20 lit dots per line, two lines
    }
}
