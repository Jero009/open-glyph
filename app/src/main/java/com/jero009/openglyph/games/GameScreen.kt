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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.gestures.Sensitivity
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.WHITE
import com.jero009.openglyph.matrix.hexOf
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.ui.Black
import com.jero009.openglyph.ui.CardShape
import com.jero009.openglyph.ui.Dim
import com.jero009.openglyph.ui.EditorGrid
import com.jero009.openglyph.ui.GhostButton
import com.jero009.openglyph.ui.GeistMono
import com.jero009.openglyph.ui.Kicker
import com.jero009.openglyph.ui.MainLabel
import com.jero009.openglyph.ui.MatrixView
import com.jero009.openglyph.ui.NtRow
import com.jero009.openglyph.ui.OpenGlyphTheme
import com.jero009.openglyph.ui.PrimaryButton
import com.jero009.openglyph.ui.Surface
import com.jero009.openglyph.ui.White as UiWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.sqrt

private const val FRAME_MS = 66L   // 15 fps

/** Full-screen game player: round matrix mirror, tilt/shake/tap controls, 15 fps loop, clean lifecycle.
 *  v2.7: coin and brick gain a customize entry (faces/idle animation, drawn level); saving restarts
 *  the game with the new setup. */
@Composable
fun GameScreen(id: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val info = remember(id) { Games.byId(id)!! }
    var configVersion by remember { mutableIntStateOf(0) }   // dialog save bumps it: game restarts
    val game = remember(id, configVersion) { createWired(context, id) }
    val frame = remember { mutableStateOf<Frame?>(null) }
    var status by remember { mutableStateOf("") }
    var paused by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(true) }
    var customizeOpen by remember { mutableStateOf(false) }
    val tiltX = remember { mutableFloatStateOf(0f) }
    val tiltY = remember { mutableFloatStateOf(0f) }

    OpenGlyphTheme {
        Column(
            Modifier.fillMaxSize().background(Black).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Kicker("GAME")
            Text(stringResource(info.nameRes), style = MaterialTheme.typography.headlineMedium, color = UiWhite)

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                MatrixView(frame.value, 13, Modifier.size(280.dp).pointerInput(game) {
                    detectTapGestures { hit -> game.onTap(hit.x / size.width) }
                })
            }

            // v2.13 (mockup 10): the score readout in one container, the actions in another.
            Box(Modifier.fillMaxWidth().background(Surface, CardShape).padding(vertical = 14.dp),
                contentAlignment = Alignment.Center) {
                Text(status, color = UiWhite, fontSize = 22.sp, fontFamily = GeistMono)
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(info.controlsRes), color = Dim, fontSize = 12.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().background(Surface, CardShape).padding(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (id == "coin" || id == "brick") {
                        GhostButton(
                            stringResource(if (id == "coin") R.string.game_customize else R.string.game_brick_level),
                            { customizeOpen = true }, Modifier.fillMaxWidth())
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(stringResource(if (paused) R.string.game_resume else R.string.game_pause),
                            { paused = !paused }, Modifier.weight(1f))
                        PrimaryButton(stringResource(R.string.game_exit), onExit, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (customizeOpen) {
        if (id == "coin") CoinCustomizeDialog(context) { customizeOpen = false; configVersion++ }
        else BrickLevelDialog(context) { customizeOpen = false; configVersion++ }
    }

    // Take the matrix while the game screen is visible. The RELEASE is imperative in the
    // lifecycle observer below: Compose freezes effect disposal while the activity is
    // stopped, so a hold released from onDispose would only land on the next resume and
    // leave the frozen game frame blocking the AOD design all night (the same stale-hold
    // class as the 2.3.1 visualizer bug). Foreground pause still shows the frame (the
    // player chose to pause and watches the mirror).
    DisposableEffect(id, visible) {
        if (visible) {
            MatrixController.connect(context)
            AppMode.own("game")
            AppMode.hold("game") { frame.value }
        }
        onDispose {
            if (visible) {
                AppMode.hold("game", null)
                AppMode.own(null)
                MatrixController.closeApp()
                MatrixController.log("game: hold released (exited)")
            }
        }
    }

    // 15 fps loop; stops on pause or when the lifecycle hides the screen. Keyed on the game
    // instance so a saved customization (new instance) takes over without leaving the screen.
    LaunchedEffect(game, paused, visible) {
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
    DisposableEffect(game, paused, visible) {
        if (paused || !visible) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return@DisposableEffect onDispose { }
        // audit Task 3: the game shake threshold derives from the ONE stored sensitivity
        val shakeThreshold = gameShakeThreshold(Sensitivity.of(Settings.shakeSensitivityRaw(context)))
        var lastShake = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val sx = e.values[0]; val sy = e.values[1]; val sz = e.values[2]
                tiltX.floatValue = (sx / 10f).coerceIn(-1f, 1f)
                tiltY.floatValue = (sy / 10f).coerceIn(-1f, 1f)
                val now = SystemClock.elapsedRealtime()
                if (isShake(sqrt(sx * sx + sy * sy + sz * sz), lastShake, now, shakeThreshold)) {
                    lastShake = now
                    game.onShake()
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }

    // Lifecycle pause: stop loop and sensors on ON_PAUSE/ON_STOP, resume on ON_RESUME.
    // The matrix hold is released HERE, imperatively: effect disposal is frozen while the
    // activity is stopped, so the release must not wait for the next recomposition.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    visible = false
                    AppMode.hold("game", null)
                    AppMode.own(null)
                    MatrixController.closeApp()
                    MatrixController.log("game: hold released (hidden)")
                }
                Lifecycle.Event.ON_RESUME -> visible = true
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** Game construction with the saved customizations (Games.create stays Android-free): brick reads
 *  the drawn level, coin the idle/face glyph refs. Deleted glyphs and empty drawings fall back to
 *  the built-in behaviour. */
private fun createWired(ctx: Context, id: String): Game = when (id) {
    "brick" -> {
        val drawn = Settings.decodeStepIcon(Settings.brickLevelHex(ctx))?.let { Brick.levelOf(it) }
        Brick(level = if (drawn.isNullOrEmpty()) Brick.DEFAULT_LEVEL else drawn)
    }
    else -> Games.create(id).also { g ->
        if (g is Coin) {
            val glyphs = Settings.customGlyphs(ctx)
            fun resolve(ref: String): CustomGlyph? =
                ref.takeIf { it.isNotEmpty() }?.let { r -> glyphs.firstOrNull { it.id == r } }
            g.idleGlyph = resolve(Settings.coinIdleRef(ctx))
            g.headsGlyph = resolve(Settings.coinHeadsRef(ctx))
            g.tailsGlyph = resolve(Settings.coinTailsRef(ctx))
        }
    }
}

/** Coin customization (v2.7): three slots (idle animation, heads, tails), each picking a gallery
 *  glyph or the built-in. Saved as glyph refs; the game restarts on close. */
@Composable
private fun CoinCustomizeDialog(ctx: Context, onDone: () -> Unit) {
    var slot by remember { mutableStateOf<String?>(null) }
    fun ref(s: String): String = when (s) {
        "heads" -> Settings.coinHeadsRef(ctx)
        "tails" -> Settings.coinTailsRef(ctx)
        else -> Settings.coinIdleRef(ctx)
    }
    fun nameOf(s: String): String? =
        ref(s).takeIf { it.isNotEmpty() }
            ?.let { r -> Settings.customGlyphs(ctx).firstOrNull { it.id == r }?.name }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.game_customize), color = UiWhite) },
        text = {
            val s = slot
            if (s == null) Column {
                listOf("idle" to R.string.game_coin_idle, "heads" to R.string.game_coin_heads,
                    "tails" to R.string.game_coin_tails).forEach { (key, label) ->
                    NtRow(onClick = { slot = key }) {
                        MainLabel(stringResource(label), nameOf(key) ?: stringResource(R.string.game_coin_builtin))
                    }
                }
            } else GlyphPickList(ctx) { picked ->
                Settings.setCoinRef(ctx, s, picked)
                slot = null
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )
}

/** The gallery glyph list shared by the game customization dialogs: one row per glyph (frame-0
 *  preview), plus a None row for the built-in. Charge-pack-managed glyphs stay hidden. */
@Composable
private fun GlyphPickList(ctx: Context, onPick: (String) -> Unit) {
    val glyphs = remember { Settings.visibleCustomGlyphs(ctx) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (glyphs.isEmpty())
            Text(stringResource(R.string.tool_custom_styles_empty),
                style = MaterialTheme.typography.bodySmall, color = Dim)
        glyphs.forEach { g ->
            NtRow(onClick = { onPick(g.id) }) {
                MatrixView(g.frame, 13, Modifier.size(32.dp))
                MainLabel(g.name)
            }
        }
        NtRow(onClick = { onPick("") }) {
            MainLabel(stringResource(R.string.charge_picker_none), stringResource(R.string.tool_icon_reset))
        }
    }
}

/** The brick level editor (v2.7): drag to place bricks, tap a brick to remove it (each stroke
 *  keeps its first cell's toggle direction), rows 10+ stay clear for the paddle. Saves as one
 *  hex frame; an empty drawing plays the built-in two rows. */
@Composable
private fun BrickLevelDialog(ctx: Context, onDone: () -> Unit) {
    var frame by remember {
        mutableStateOf(Settings.decodeStepIcon(Settings.brickLevelHex(ctx)) ?: Frame(13 * 13))
    }
    var stroke by remember { mutableStateOf<Int?>(null) }   // 255/0, decided by the stroke's first cell
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.game_brick_level), color = UiWhite) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EditorGrid(frame, Modifier.fillMaxWidth().aspectRatio(1f),
                    onStrokeStart = { stroke = null },
                    onPaint = { x, y ->
                        if (y <= 9 && inCircle(13, x, y)) {
                            val i = y * 13 + x
                            val v = stroke ?: run { val nv = if (frame[i] > 0) 0 else WHITE; stroke = nv; nv }
                            if (frame[i] != v) frame = frame.copyOf().also { it[i] = v }
                        }
                    })
                Text(stringResource(R.string.game_brick_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(stringResource(R.string.editor_clear),
                        { frame = Frame(13 * 13); stroke = null }, Modifier.weight(1f))
                    GhostButton(stringResource(R.string.game_brick_default),
                        { frame = levelFrame(Brick.DEFAULT_LEVEL); stroke = null }, Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { Settings.setBrickLevelHex(ctx, hexOf(frame)); onDone() }) {
                Text(stringResource(R.string.settings_save).uppercase(), color = UiWhite)
            }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )
}

/** A level map -> its 13x13 frame (the editor draft for the built-in rows). */
private fun levelFrame(level: Map<Pair<Int, Int>, Int>): Frame =
    Frame(13 * 13).also { f -> level.forEach { (c, v) -> f[c.second * 13 + c.first] = v } }
