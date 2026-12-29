package com.jero009.openglyph.gestures

/** WP-B5 (Museum 16.5) A10: the gesture debug log. One `gest ...` line per armed state change
 *  and per fire/reject reason, delivered through [sink] (the runtime wires it to
 *  MatrixController.log, which shows in Settings > Diagnostics). Optional CSV debug file
 *  (timestamp,x,y,z + reason, Museum 16.5) behind [csvEnabled]/[csvFile]. Pure: sink is
 *  injected so plain JVM tests can capture lines. */
object GestureLog {
    /** Where `gest ...` lines go; set by [GestureRuntime] to MatrixController::log. */
    @Volatile var sink: (String) -> Unit = {}

    /** Optional CSV debug (timestamp,x,y,z,reason) - off by default (GestureStore toggle). */
    @Volatile var csvEnabled: Boolean = false
    @Volatile var csvFile: java.io.File? = null

    fun armed(msg: String) = emit("gest armed: $msg")
    fun disarmed(msg: String) = emit("gest disarmed: $msg")
    fun fire(event: String) = emit("gest fire: $event")
    fun reject(reason: String) = emit("gest reject: $reason")

    /** The one log line shape (A10): `gest ...` into MatrixController.lines via the sink. */
    private fun emit(line: String) {
        sink(line)
        val f = csvFile
        if (csvEnabled && f != null) {
            runCatching {
                f.appendText("${System.currentTimeMillis()},$line\n")
            }
        }
    }
}
