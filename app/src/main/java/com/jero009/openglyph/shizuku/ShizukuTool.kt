package com.jero009.openglyph.shizuku

import android.content.pm.PackageManager
import com.jero009.openglyph.matrix.MatrixController
import rikka.shizuku.Shizuku

/** Shizuku/Shevery bridge (the Essential Island pattern, proven with Shevery): the shell runs
 *  through Shizuku's (private, reflection-invoked) newProcess - no user service, no AIDL. The
 *  server delivers the binder to the app's ShizukuProvider when the SERVER starts; a freshly
 *  installed app must wait for that push, so restart the server once after installing.
 *
 *  Lifecycle: [init] registers the binder/permission listeners from MainActivity.onCreate; the
 *  UI reads [state]. */
object ShizukuTool {
    const val REQUEST_CODE = 4201

    /** UI-visible state; compose reads this directly. */
    val state = androidx.compose.runtime.mutableStateOf(State())

    data class State(val binderAlive: Boolean = false, val permitted: Boolean = false)

    private var pkg = ""
    private var initialized = false

    /** Registers listeners. Idempotent - callable from MainActivity.onCreate AND
     *  TriggerService.onCreate (the pin enforcement needs the state while the app UI is closed). */
    fun init(packageName: String) {
        pkg = packageName
        if (initialized) return
        initialized = true
        Shizuku.addBinderReceivedListenerSticky {
            state.value = State(binderAlive = true, permitted = permittedOrDefault())
        }
        Shizuku.addBinderDeadListener {
            state.value = State(binderAlive = false, permitted = false)
        }
        Shizuku.addRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE) state.value = state.value.copy(
                permitted = grantResult == PackageManager.PERMISSION_GRANTED)
        }
    }

    private fun permittedOrDefault(): Boolean =
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    /** Requests the Shizuku permission; the result arrives on the listener registered in [init]. */
    fun requestPermission() {
        if (Shizuku.pingBinder()) Shizuku.requestPermission(REQUEST_CODE)
    }

    /** Shizuku.newProcess is private in the API - Essential Island calls it reflectively, and so
     *  do we (null when Shizuku is dead or not permitted). */
    private fun newProcess(cmd: Array<String>): Process? = runCatching {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        ).apply { isAccessible = true }
        m.invoke(null, cmd, null, null) as Process
    }.onFailure { MatrixController.log("shizuku newProcess failed: $it") }.getOrNull()

    /** Runs one shell command as the shell uid; null when Shizuku is dead or not permitted. */
    fun runShell(command: String): String? {
        if (!state.value.permitted) return null
        return try {
            val p = newProcess(arrayOf("sh", "-c", command)) ?: return null
            val out = p.inputStream.bufferedReader().use { it.readText() }
            p.waitFor()
            out
        } catch (t: Throwable) {
            MatrixController.log("shizuku run failed: $t")
            null
        }
    }

    /** The three settings namespaces joined - the caller filters for glyph-related lines. */
    fun settingsDump(): String? =
        runShell("settings list secure; settings list global; settings list system")

    /** The system Charging meter key (verified from Jernej's dump 2026-12-20): the built-in
     *  wiggle-while-face-down-charging animation that Nothing OS keeps re-enabling. */
    const val CHARGING_METER_KEY = "flip_to_glyph_charging_meter_enabled"

    /** Pins the Charging meter off, whatever namespace Nothing stored it in (idempotent shell loop). */
    fun pinChargingMeterOff(): String? =
        runShell("for ns in secure global system; do v=\$(settings get \$ns $CHARGING_METER_KEY); " +
            "if [ \"\$v\" != \"null\" ] && [ -n \"\$v\" ]; then settings put \$ns $CHARGING_METER_KEY 0; fi; done")

    /** Restores the Charging meter to enabled (full undo of [pinChargingMeterOff]). */
    fun restoreChargingMeter(): String? =
        runShell("for ns in secure global system; do v=\$(settings get \$ns $CHARGING_METER_KEY); " +
            "if [ \"\$v\" != \"null\" ] && [ -n \"\$v\" ]; then settings put \$ns $CHARGING_METER_KEY 1; fi; done")

    /** Pure (JVM tested): settings-dump lines that could hold the glyph feature toggles. */
    fun filterGlyphSettings(dump: String): List<String> = dump.lines()
        .filter { Regex("charging|glyph|meter|flip|aod", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        .distinct()
}
