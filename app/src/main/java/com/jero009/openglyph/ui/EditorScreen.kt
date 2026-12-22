package com.jero009.openglyph.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R
import com.jero009.openglyph.data.GLYPH_TYPE_DESIGN
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.glyphToJson
import com.jero009.openglyph.data.sanitizeFileName
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.designs.copyName
import com.jero009.openglyph.designs.designSnapshotFrames
import com.jero009.openglyph.import.GifImport
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.cleared
import com.jero009.openglyph.matrix.inCircle
import com.jero009.openglyph.matrix.inverted
import com.jero009.openglyph.matrix.normalizeToFull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.roundToInt

private enum class EditorTool { BRUSH, ERASER }

/** The whole editor document: every frame plus the frame being edited (undo/redo snapshots this). */
private data class EditorDoc(val frames: List<Frame>, val current: Int) {
    val frame: Frame get() = frames[current.coerceIn(frames.indices)]
}

private val FRAME_DURATIONS = listOf(100, 200, 500, 1000)

/** The design behind a COPY & EDIT id: a built-in or a saved custom glyph; null when it is gone. */
private fun copySource(ctx: android.content.Context, id: String): Design? =
    Designs.byId(id) ?: Designs.customDesigns(ctx).firstOrNull { it.id == id }

/** v3 Glyph-Museum editor: brush + eraser with brightness, undo/redo, multi-frame animation preview.
 *  With [stepBucket] (opened from the volume STEP ICONS rows) the document saves into the step icon
 *  pack for that bucket: no name, no DESIGN/ICON choice - the bucket is the identity.
 *  With [chargeBucket] the document saves into the charge pack slot for that bucket;
 *  [chargePackId] (v2.7) targets a named pack (the UNPLUGGED pack) instead of the active one.
 *  With [copyFromDesignId] (COPY & EDIT on a design detail, v2.3.5) the document prefills from the
 *  design's frames (clocks as 3 spread snapshots) and the name defaults to "<original> copy". */
@Composable
fun EditorScreen(glyphId: String?, stepBucket: Int? = null, chargeBucket: Int? = null,
                 chargePackId: String? = null, copyFromDesignId: String? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefill = remember(glyphId, stepBucket, chargeBucket, copyFromDesignId) {
        when {
            // step buckets: your saved drawing, or the nearest drawn step as a template to extend
            stepBucket != null -> (Settings.stepIcon(ctx, stepBucket) ?: Settings.stepTemplate(ctx, stepBucket))?.let {
                com.jero009.openglyph.data.CustomGlyph("", "", listOf(it))
            }
            // charge buckets: your saved glyph (with its frame timings), or the nearest assigned
            // bucket's glyph as the template - multi-frame animations carry over (v2.6)
            chargeBucket != null -> Settings.chargeTemplate(ctx, chargeBucket, chargePackId)?.let {
                com.jero009.openglyph.data.CustomGlyph("", "", it.frames, it.frameDurMs, it.frameDurMsList)
            }
            // copy & edit: the design's frames as a plain editable document (original untouched)
            copyFromDesignId != null -> copySource(ctx, copyFromDesignId)?.let { d ->
                com.jero009.openglyph.data.CustomGlyph("",
                    copyName(nameOf(d, ctx)), designSnapshotFrames(d, 13, LocalDateTime.now()),
                    animationDelayMs(d).toInt())
            }
            else -> glyphId?.let { id -> Settings.customGlyphs(ctx).firstOrNull { it.id == id } }
        }
    }
    var doc by remember(glyphId, chargeBucket, copyFromDesignId) {
        mutableStateOf(EditorDoc(prefill?.frames?.map { it.copyOf() } ?: listOf(cleared()), 0))
    }
    var durMs by remember(glyphId, chargeBucket, copyFromDesignId) { mutableIntStateOf(prefill?.frameDurMs ?: 200) }
    var durList by remember(glyphId, chargeBucket, copyFromDesignId) { mutableStateOf(prefill?.frameDurMsList) }
    var tool by remember { mutableStateOf(EditorTool.BRUSH) }
    var brightness by remember { mutableIntStateOf(255) }
    var undo by remember(glyphId, stepBucket, copyFromDesignId) { mutableStateOf(emptyList<EditorDoc>()) }
    var redo by remember(glyphId, stepBucket, copyFromDesignId) { mutableStateOf(emptyList<EditorDoc>()) }
    var strokeOpen by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var saveOpen by remember { mutableStateOf(false) }
    var savedForExport by remember { mutableStateOf<String?>(null) }
    var name by remember(glyphId, stepBucket, chargeBucket, copyFromDesignId) { mutableStateOf(prefill?.name ?: "") }
    var gifError by remember { mutableStateOf<GifImport.Result?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun push(next: EditorDoc) { undo = (undo + doc).takeLast(64); redo = emptyList(); doc = next }

    fun paint(x: Int, y: Int) {
        if (!inCircle(13, x, y)) return
        val i = y * 13 + x
        val v = if (tool == EditorTool.BRUSH) brightness.coerceIn(0, 255) else 0
        val f = doc.frame
        if (f.getOrNull(i) == v) return
        if (!strokeOpen) { undo = (undo + doc).takeLast(64); redo = emptyList(); strokeOpen = true }
        val next = f.copyOf().also { it[i] = v }
        doc = doc.copy(frames = doc.frames.toMutableList().also { it[doc.current] = next })
    }

    fun selectFrame(i: Int) { if (i != doc.current) push(doc.copy(current = i)) }
    fun addFrame() { durList = null; push(EditorDoc(doc.frames + doc.frame.copyOf(), doc.frames.size)) }
    fun deleteFrame(i: Int) {
        if (doc.frames.size <= 1) return
        val frames = doc.frames.toMutableList().also { it.removeAt(i) }
        val current = when {
            i < doc.current -> doc.current - 1
            else -> doc.current.coerceAtMost(frames.size - 1)
        }
        push(EditorDoc(frames, current))
    }
    fun cycleDuration() { durMs = FRAME_DURATIONS.firstOrNull { it > durMs } ?: FRAME_DURATIONS.first() }

    fun undoOnce() {
        if (undo.isEmpty()) return
        redo = redo + doc
        doc = undo.last()
        undo = undo.dropLast(1)
    }
    fun redoOnce() {
        if (redo.isEmpty()) return
        undo = undo + doc
        doc = redo.last()
        redo = redo.dropLast(1)
    }

    /** GIF import: system file picker (image/gif), decode off the main thread, frames land in the
     *  document with the GIF's durations folded into FRAME TIME; errors open a dialog. */
    val gifPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && stepBucket == null) scope.launch(Dispatchers.IO) {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            when (val r = bytes?.let { GifImport().decode(it) } ?: GifImport.Result.Failed) {
                is GifImport.Result.TooManyFrames -> gifError = r
                is GifImport.Result.Failed -> gifError = r
                is GifImport.Result.Ok -> {
                    push(EditorDoc(r.frames.map { it.copyOf() }, 0))
                    durMs = GifImport.averageFrameTime(r.durationsMs)
                    durList = r.durationsMs.take(r.frames.size).map { it.coerceIn(20, 2000) }
                    snackbar.showSnackbar(ctx.getString(R.string.editor_gif_imported, r.frames.size, r.totalMs))
                }
            }
        }
    }

    fun save() {
        if (stepBucket != null) Settings.setStepIcon(ctx, stepBucket, doc.frame)
        else if (chargeBucket != null) {
            // charging pack: the glyph lands in the gallery (name + timings) AND the bucket slot
            // (chargePackId routes the slot into a named pack, v2.7 unplugged)
            val saved = name.trim().ifEmpty { "glyph" }
            Settings.addCustomGlyph(ctx, saved, doc.frames, durMs, durList?.takeIf { it.size == doc.frames.size })
            val ref = "custom:" + Settings.sanitizeGlyphName(saved)
            if (chargePackId != null) Settings.setChargeGlyphIn(ctx, chargePackId, chargeBucket, ref)
            else Settings.setChargeGlyph(ctx, chargeBucket, ref)
        }
        else Settings.addCustomGlyph(ctx, name.trim().ifEmpty { "glyph" }, doc.frames, durMs, durList?.takeIf { it.size == doc.frames.size })
        Toast.makeText(ctx, R.string.ui_saved, Toast.LENGTH_SHORT).show()
        onBack()
    }

    /** v2.3.3: the DESIGN save keeps the editor alive and offers to share the just-drawn glyph. */
    fun saveDesignAndOfferExport() {
        val saved = name.trim().ifEmpty { "glyph" }
        Settings.addCustomGlyph(ctx, saved, doc.frames, durMs, durList?.takeIf { it.size == doc.frames.size })
        savedForExport = saved
    }

    if (playing) LaunchedEffect(playing, durMs, doc.frames.size) {
        while (true) { delay(durMs.toLong()); doc = doc.copy(current = (doc.current + 1) % doc.frames.size) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.editor_kicker))
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        Text(stringResource(R.string.editor_hint), style = MaterialTheme.typography.bodySmall, color = Dim)

        EditorGrid(doc.frame, Modifier.fillMaxWidth().aspectRatio(1f),
            onStrokeStart = { strokeOpen = false }, onPaint = ::paint)

        Segmented(listOf(stringResource(R.string.editor_brush), stringResource(R.string.editor_eraser)), tool.ordinal) {
            tool = EditorTool.entries[it]
        }

        NtCard {
            SliderRow(stringResource(R.string.settings_brightness), brightness.toFloat(), 0f..255f,
                valueText = brightness.toString(), steps = 254) { brightness = it.roundToInt() }
            // 2.6.2: glyphs painted at a low brush value stay dim forever - one tap lifts the
            // brightest dot of every frame to 255 (shading ratios preserved)
            GhostButton(stringResource(R.string.editor_normalize_full), { push(EditorDoc(normalizeToFull(doc.frames), doc.current)) },
                Modifier.fillMaxWidth())
        }

        if (stepBucket == null)
            GhostButton(stringResource(R.string.editor_import_gif),
                { gifPicker.launch(arrayOf("image/gif")) }, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(stringResource(R.string.editor_clear), { push(EditorDoc(doc.frames.mapIndexed { i, f ->
                if (i == doc.current) cleared() else f
            }, doc.current)) }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.tool_invert), { push(EditorDoc(doc.frames.toMutableList().also {
                it[doc.current] = inverted(doc.frame)
            }, doc.current)) }, Modifier.weight(1f))
            GhostButton(stringResource(R.string.editor_undo), ::undoOnce, Modifier.weight(1f), enabled = undo.isNotEmpty())
            GhostButton(stringResource(R.string.editor_redo), ::redoOnce, Modifier.weight(1f), enabled = redo.isNotEmpty())
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (playing) PrimaryButton(stringResource(R.string.editor_stop), { playing = false })
            else GhostButton(stringResource(R.string.editor_play), { playing = true })
            Kicker(stringResource(R.string.editor_frame_time))
            Chip("$durMs MS", onClick = ::cycleDuration)
        }

        SectionHeader(stringResource(R.string.editor_frames))
        Text(stringResource(R.string.editor_frames_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(doc.frames) { i, f ->
                val selected = i == doc.current
                val frameCd = stringResource(R.string.cd_frame, i + 1)
                val selectLabel = stringResource(R.string.cd_select_frame)
                val deleteCd = stringResource(R.string.cd_delete_frame)
                Box(Modifier.size(56.dp)) {
                    Box(Modifier.fillMaxSize().background(Black, CircleShape)
                        .border(1.dp, if (selected) White else Hairline, CircleShape)
                        .semantics { contentDescription = frameCd }
                        .clickable(onClickLabel = selectLabel) { selectFrame(i) }
                        .padding(4.dp)) {
                        MatrixView(f, 13, Modifier.fillMaxSize())
                    }
                    if (doc.frames.size > 1) Text("X",
                        style = MaterialTheme.typography.labelSmall, color = SignalRed,
                        modifier = Modifier.align(Alignment.TopEnd)
                            .background(Black, CircleShape)
                            .border(1.dp, SignalRed, CircleShape)
                            .semantics { contentDescription = deleteCd }
                            .clickable { deleteFrame(i) }
                            .padding(horizontal = 5.dp, vertical = 2.dp))
                }
            }
            item {
                val addCd = stringResource(R.string.cd_add_frame)
                Box(Modifier.size(56.dp).background(SurfaceHigh, CircleShape)
                    .semantics { contentDescription = addCd }
                    .clickable { addFrame() },
                    contentAlignment = Alignment.Center) {
                    Text("+", style = MaterialTheme.typography.titleLarge, color = White)
                }
            }
        }

        PrimaryButton(stringResource(R.string.settings_save), { saveOpen = true }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (saveOpen) AlertDialog(
        onDismissRequest = { saveOpen = false },
        title = { Text(stringResource(R.string.editor_save_as), color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MatrixView(doc.frame, 13, Modifier.height(80.dp).fillMaxWidth())
                if (stepBucket != null) Kicker(stringResource(R.string.editor_save_step, stepBucket))
                else if (chargeBucket != null) Kicker(stringResource(R.string.editor_save_charge,
                    chargeBucketLabel(chargeBucket, Settings.chargeFine(ctx))))
                else if (doc.frames.size > 1) Kicker("${doc.frames.size} × $durMs MS")
                if (stepBucket == null) OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.settings_name_hint), color = Dim) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                        focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
            }
        },
        confirmButton = {
            if (stepBucket != null || chargeBucket != null) {
                TextButton(onClick = { saveOpen = false; save() }) {
                    Text(stringResource(R.string.settings_save).uppercase(), color = White)
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { saveOpen = false; saveDesignAndOfferExport() }) {
                    Text(stringResource(R.string.editor_save_design).uppercase(), color = White)
                }
                TextButton(onClick = { saveOpen = false; save() }) {
                    Text(stringResource(R.string.editor_save_icon).uppercase(), color = White)
                }
            }
        },
        dismissButton = { TextButton(onClick = { saveOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )

    savedForExport?.let { saved ->
        AlertDialog(
            onDismissRequest = onBack,
            title = { Text(stringResource(R.string.editor_saved_title), color = White) },
            text = { Text(stringResource(R.string.editor_export_hint), color = Dim) },
            confirmButton = {
                TextButton(onClick = {
                    GlyphShare.share(ctx, sanitizeFileName(saved) + ".glyph",
                        glyphToJson(saved, GLYPH_TYPE_DESIGN, doc.frames, durMs, durList?.takeIf { it.size == doc.frames.size }))
                    onBack()
                }) { Text(stringResource(R.string.ui_export).uppercase(), color = White) }
            },
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.ui_done).uppercase(), color = Dim) } },
            containerColor = Surface,
        )
    }

    if (gifError != null) AlertDialog(
        onDismissRequest = { gifError = null },
        title = { Text(stringResource(R.string.editor_gif_title), color = White) },
        text = {
            Text(when (val e = gifError) {
                is GifImport.Result.TooManyFrames -> stringResource(R.string.editor_gif_too_many, e.count)
                else -> stringResource(R.string.editor_gif_failed)
            }, color = Dim)
        },
        confirmButton = { TextButton(onClick = { gifError = null }) { Text("OK", color = White) } },
        containerColor = Surface,
    )
}

/** Tappable round mirror of the current frame: brush/erase strokes (one undo push per stroke),
 *  dots drawn by brightness, corners outside the circle disabled. Shared with the brick level
 *  editor (v2.7). */
@Composable
internal fun EditorGrid(frame: Frame, modifier: Modifier = Modifier, onStrokeStart: () -> Unit, onPaint: (Int, Int) -> Unit) {
    val paint by rememberUpdatedState(onPaint)
    val start by rememberUpdatedState(onStrokeStart)
    Canvas(modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            start()
            fun paintAt(off: Offset) {
                val cell = minOf(size.width, size.height) / 13f
                val x = (off.x / cell).toInt(); val y = (off.y / cell).toInt()
                if (x in 0 until 13 && y in 0 until 13) paint(x, y)
            }
            paintAt(down.position)
            drag(down.id) { change -> paintAt(change.position); change.consume() }
        }
    }) {
        val cell = size.minDimension / 13f
        for (y in 0 until 13) for (x in 0 until 13) {
            val v = frame.getOrNull(y * 13 + x) ?: 0
            val on = v > 0 || v < 0              // < 0 is 0xFFFFFFFF (ARGB white)
            drawCircle(
                color = Color.White,
                radius = cell * 0.42f,
                center = Offset(x * cell + cell / 2, y * cell + cell / 2),
                alpha = when {
                    on -> ((v and 0xFF) / 255f).coerceAtLeast(0.25f)
                    inCircle(13, x, y) -> 0.14f
                    else -> 0.06f                // disabled: outside the round window
                },
            )
        }
    }
}
