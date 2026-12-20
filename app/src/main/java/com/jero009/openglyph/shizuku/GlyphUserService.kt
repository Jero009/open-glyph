package com.jero009.openglyph.shizuku

import android.content.Context

/** Runs inside the Shizuku server process as the shell uid. Every method executes at shell
 *  privilege - the reason this exists is reading/writing Nothing's glyph system settings that
 *  the app cannot touch with its own permissions (e.g. the system Charging meter toggle that
 *  Nothing keeps re-enabling). Exit is required by the Shizuku user-service contract. */
class GlyphUserService : IGlyphUserService.Stub() {

    override fun runCommand(command: String): String = try {
        val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        out
    } catch (t: Throwable) {
        "ERROR: $t"
    }

    override fun exit() {
        System.exit(0)
    }
}
