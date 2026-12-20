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

    /** Keys of every SYSTEM charging animation our app replaces. NEVER includes led_effect_enable
     *  - that is the GLYPH MASTER switch (alpha17 lesson). */
    val PINNED_KEYS = listOf(
        CHARGING_METER_KEY,
        "led_effect_charging_enable",
        "led_effect_wlr_charging_enable",
        "led_effect_gestures_flip_ebable",
        "nt_first_charging")

    /** The glyph master key. NEVER write 0 to it - 0 disables the entire Glyph Interface. */
    const val GLYPH_MASTER_KEY = "led_effect_enable"

    /** The glyph master switch, as its own shell segment. EVERY command this object runs asserts
     *  master=1: the pin never touches it, and both the switch-on and the restore paths re-assert
     *  it, so a master left at 0 by the old alpha17 build heals on the first toggle (v2.6.0-alpha19). */
    private const val MASTER_ON =
        "settings put secure $GLYPH_MASTER_KEY 1; settings put global $GLYPH_MASTER_KEY 1; settings put system $GLYPH_MASTER_KEY 1"

    /** Shared shell loop: for each key, pin it to [value] in ALL three namespaces - an
     *  unconditional write creates keys Nothing only keeps as in-code defaults (an existence
     *  check would skip exactly those, which is why the first pin missed the plug-in effect). */
    private fun pinKeysTo(value: Int): String? = runShell(
        PINNED_KEYS.joinToString("; ") { key ->
            "settings put secure $key $value; settings put global $key $value; settings put system $key $value"
        })

    /** Pins ALL system charging animations off (meter + plug-in + wireless LED effects) and
     *  always re-asserts glyph master=1 (self-heals a master left at 0 by older builds). */
    fun pinChargingAnimationsOff(): String? = runShell(pinKeysTo(0) + "; " + MASTER_ON)

    /** Full undo of [pinChargingAnimationsOff] - every key back to enabled AND master re-asserted. */
    fun restoreChargingAnimations(): String? = runShell(pinKeysTo(1) + "; " + MASTER_ON)

    /** Pure (JVM tested): settings-dump lines that could hold the glyph feature toggles. Broad:
     *  the plug-in bolt key did not match the first filter (no "charging" in its name). */
    fun filterGlyphSettings(dump: String): List<String> = dump.lines()
        .filter { Regex("charging|charge|glyph|meter|flip|aod|led_|nt_|anim|toy", RegexOption.IGNORE_CASE)
            .containsMatchIn(it) }
        .distinct()
}
