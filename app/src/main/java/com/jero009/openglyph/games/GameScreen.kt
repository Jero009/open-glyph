package com.jero009.openglyph.games

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jero009.openglyph.R
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.MatrixView
import com.jero009.openglyph.ui.OpenGlyphTheme
import com.jero009.openglyph.ui.White
import com.jero009.openglyph.ui.WindowGrey
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.sqrt

private const val FRAME_MS = 66L   // 15 fps

/** Full-screen game player: round matrix mirror, tilt/shake/tap controls, 15 fps loop, clean lifecycle. */
@Composable
fun GameScreen(id: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val info = remember(id) { Games.byId(id)!! }
    val game = remember(id) { Games.create(id) }
    val frame = remember { mutableStateOf<Frame?>(null) }
    var status by remember { mutableStateOf("") }
    var paused by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(true) }
    val tiltX = remember { mutableFloatStateOf(0f) }
    val tiltY = remember { mutableFloatStateOf(0f) }

    OpenGlyphTheme {
        Column(
            Modifier.fillMaxSize().background(Black).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("GAME", color = WindowGrey, fontSize = 12.sp, letterSpacing = 2.sp)
            Text(stringResource(info.nameRes), color = White, fontSize = 28.sp)

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                MatrixView(frame.value, 13, Modifier.size(260.dp).pointerInput(id) {
                    detectTapGestures { hit -> game.onTap(hit.x / size.width) }
                })
            }

            Text(status, color = White, fontSize = 20.sp)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(info.controlsRes), color = WindowGrey, fontSize = 12.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { paused = !paused }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (paused) R.string.game_resume else R.string.game_pause))
                }
                Button(onClick = onExit, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.game_exit))
                }
            }
        }
    }

    // Take the matrix on enter, release it on exit
    DisposableEffect(id) {
        MatrixController.connect(context)
        AppMode.own("game")
        AppMode.hold("game") { frame.value }
        onDispose {
            AppMode.hold("game", null)
            AppMode.own(null)
            MatrixController.closeApp()
        }
    }

    // 15 fps loop; stops on pause or when the lifecycle hides the screen
    LaunchedEffect(id, paused, visible) {
        MatrixController.connect(context)
        if (paused || !visible) return@LaunchedEffect
        while (isActive) {
            val f = game.step(FRAME_MS, tiltX.floatValue, tiltY.floatValue)
            frame.value = f
            MatrixController.showApp(f)
            status = game.status()
            delay(FRAME_MS)
        }
    }

    // Accelerometer (game rate) with shake detection, only while the game runs
    DisposableEffect(id, paused, visible) {
        if (paused || !visible) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return@DisposableEffect onDispose { }
        var lastShake = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val sx = e.values[0]; val sy = e.values[1]; val sz = e.values[2]
                tiltX.floatValue = (sx / 10f).coerceIn(-1f, 1f)
                tiltY.floatValue = (sy / 10f).coerceIn(-1f, 1f)
                val now = SystemClock.elapsedRealtime()
                if (isShake(sqrt(sx * sx + sy * sy + sz * sz), lastShake, now)) {
                    lastShake = now
                    game.onShake()
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }

    // Lifecycle pause: stop loop and sensors on ON_PAUSE/ON_STOP, resume on ON_RESUME
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> visible = false
                Lifecycle.Event.ON_RESUME -> visible = true
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}
