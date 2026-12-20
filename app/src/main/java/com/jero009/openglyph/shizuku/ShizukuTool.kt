package com.jero009.openglyph.shizuku

import android.content.ComponentName
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Shizuku bridge: lets Open Glyph run shell-level commands on the phone (reading and pinning
 *  Nothing's glyph system settings) once the user has Shizuku running and grants permission.
 *
 *  Lifecycle: [init] registers the binder/permission listeners from MainActivity.onCreate; the
 *  UI reads [state]. Shell access goes through [GlyphUserService], bound on demand. */
object ShizukuTool {
    const val REQUEST_CODE = 4201

    /** UI-visible state; compose reads this directly. */
    val state = androidx.compose.runtime.mutableStateOf(State())

    data class State(val binderAlive: Boolean = false, val permitted: Boolean = false)

    private var userService: IGlyphUserService? = null
    private var pkg = ""

    /** Registers listeners. Call once from MainActivity.onCreate. Works with any Shizuku-API
     *  compatible server (Shizuku, Shevery, ...). */
    fun init(packageName: String) {
        pkg = packageName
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

    /** Binds the shell user service (idempotent) and calls [onReady] with the service, or null
     *  when Shizuku is dead or not yet permitted. */
    fun ensureService(pkg: String, onReady: (IGlyphUserService?) -> Unit) {
        userService?.let { onReady(it); return }
        if (!state.value.binderAlive || !state.value.permitted) { onReady(null); return }
        val args = Shizuku.UserServiceArgs(ComponentName(pkg, GlyphUserService::class.java.name))
            .processNameSuffix("shell").version(1)
        Shizuku.bindUserService(args, object : android.content.ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: android.os.IBinder?) {
                userService = IGlyphUserService.Stub.asInterface(binder)
                onReady(userService)
            }
            override fun onServiceDisconnected(name: ComponentName?) { userService = null }
        })
    }

    /** Runs one command via the bound user service; null when the service is not up. */
    fun run(cmd: String): String? = try {
        userService?.runCommand(cmd)
    } catch (t: Throwable) {
        MatrixBridge.log("shizuku run failed: $t")
        null
    }

    /** Binds the service if needed and runs [block] with it on the CALLER's thread (call from a
     *  background dispatcher - this blocks up to 10 s on the binder round trip). */
    fun ensureServiceAndRun(pkg: String, block: (IGlyphUserService?) -> String?): String? {
        var result: String? = null
        val latch = java.util.concurrent.CountDownLatch(1)
        ensureService(pkg) { svc -> result = block(svc); latch.countDown() }
        latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
        return result
    }

    /** The three settings namespaces joined - the caller filters for glyph-related lines. */
    fun settingsDump(): String? = run("settings list secure; echo -n '\n'; settings list global; echo -n '\n'; settings list system")

    /** Pure (JVM tested): settings-dump lines that could hold the glyph feature toggles. */
    fun filterGlyphSettings(dump: String): List<String> = dump.lines()
        .filter { Regex("charging|glyph|meter|flip|aod", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        .distinct()
}

/** Tiny indirection so this object stays usable from non-UI paths without a Compose import. */
private object MatrixBridge {
    fun log(s: String) = com.jero009.openglyph.matrix.MatrixController.log(s)
}
