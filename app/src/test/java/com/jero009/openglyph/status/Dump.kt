package com.jero009.openglyph.status

import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.sideOf
import java.io.File

/** PPM snapshot for visual review (same format as MatrixTest.dump; convert with PIL on the PC). */
internal fun dump(name: String, f: Frame) {
    val n = sideOf(f)
    val dir = File("build/reports/frames").apply { mkdirs() }
    File(dir, "$name.ppm").writeText(buildString {
        append("P3\n$n $n\n255\n")
        f.forEach { v -> val g = v and 0xFF; append("$g $g $g\n") }
    })
}
