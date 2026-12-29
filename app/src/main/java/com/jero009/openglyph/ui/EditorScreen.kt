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
import com.jero009.openglyph.data.GlyphParseResult
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.data.glyphToJson
import com.jero009.openglyph.data.parseGlyphJson
import com.jero009.openglyph.data.sanitizeFileName
import com.jero009.openglyph.designs.Design
import com.jero009.openglyph.designs.Designs
import com.jero009.openglyph.designs.animationDelayMs
import com.jero009.openglyph.designs.copyName
import com.jero009.openglyph.designs.designSnapshotFrames
import com.jero009.openglyph.import.GifImport
import com.jero009.openglyph.matrix.Frame
// wp:b12-editor
import com.jero009.openglyph.matrix.PlaybackMode
import com.jero009.openglyph.matrix.SelectionMode
import com.jero009.openglyph.matrix.copied
import com.jero009.openglyph.matrix.droppedOutside
import com.jero009.openglyph.matrix.floodShape
import com.jero009.openglyph.matrix.floodTone
import com.jero009.openglyph.matrix.moved
import com.jero009.openglyph.matrix.onionComposite
import com.jero009.openglyph.matrix.playbackOf
import com.jero009.openglyph.import.EmojiImport
import com.jero009.openglyph.import.RawImport
import com.jero009.openglyph.tools.ExportStl
import com.jero009.openglyph.tools.ExportStl.StlGeometry
import com.jero009.openglyph.tools.ExportStl.StlMode
import com.jero009.openglyph.import.VideoImport
// /wp:b12-editor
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

    // wp:b12-editor: onion skin, selection, playback (preview-only per D4), autosave + unsaved guard
    var dirty by remember(glyphId, stepBucket, chargeBucket, copyFromDesignId) { mutableStateOf(false) }
    var onionOn by remember { mutableStateOf(false) }
    var onionCount by remember { mutableIntStateOf(2) }
    var onionOpacity by remember { mutableIntStateOf(20) }
    var fillTone by remember { mutableStateOf(false) }          // false = CS connected shape, true = ST tone
    var selAction by remember { mutableStateOf(SelectionMode.SELECT) }
    var selection by remember { mutableStateOf(emptySet<Int>()) }
    var playbackMode by remember { mutableStateOf(PlaybackMode.LOOP) }
    var fps by remember { mutableIntStateOf(12) }
    var autosave by remember { mutableStateOf(Settings.autosaveEnabled(ctx)) }
    var pendingShift by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var playTick by remember { mutableIntStateOf(0) }
    // wp:b12-editor wiring (integrator fix): import + STL entry points and the draft-restore guard
    var importFrames by remember { mutableIntStateOf(12) }
    var importThreshold by remember { mutableIntStateOf(50) }
    var importDither by remember { mutableStateOf(false) }
    var emojiOpen by remember { mutableStateOf(false) }
    var emojiText by remember { mutableStateOf("") }
    var rawOpen by remember { mutableStateOf(false) }
    var rawFormat by remember { mutableIntStateOf(0) }   // 0 Museum JSON, 1 pixel array, 2 frame list
    var rawText by remember { mutableStateOf("") }
    var stlOpen by remember { mutableStateOf(false) }
    var stlCutout by remember { mutableStateOf(false) }
    var stlBase by remember { mutableStateOf("3.0") }
    var stlPixH by remember { mutableStateOf("2.0") }
    var stlPixS by remember { mutableStateOf("2.5") }
    var restoreDraftOpen by remember { mutableStateOf(false) }
    // /wp:b12-editor wiring
    // /wp:b12-editor

    fun push(next: EditorDoc) { undo = (undo + doc).takeLast(64); redo = emptyList(); dirty = true; doc = next }

    // wp:b12-editor: MOVE/COPY the selection by one dot; outside-drop warns first (mockup)
    fun shiftSelection(dx: Int, dy: Int) {
        if (selection.isEmpty()) return
        val dropped = droppedOutside(selection, 13, dx, dy)
        if (dropped.isNotEmpty()) { pendingShift = dx to dy; return }   // warn before overwriting
        val f = if (selAction == SelectionMode.MOVE) moved(doc.frame, 13, selection, dx, dy)
                else copied(doc.frame, 13, selection, dx, dy)
        push(EditorDoc(doc.frames.toMutableList().also { it[doc.current] = f }, doc.current))
        selection = selection.mapNotNull { i ->
            val x = i % 13 + dx; val y = i / 13 + dy
            if (x in 0 until 13 && y in 0 until 13 && inCircle(13, x, y)) y * 13 + x else null
        }.toSet()
    }
    // /wp:b12-editor

    fun paint(x: Int, y: Int) {
        if (!inCircle(13, x, y)) return
        val i = y * 13 + x
        val v = if (tool == EditorTool.BRUSH) brightness.coerceIn(0, 255) else 0
        val f = doc.frame
        if (f.getOrNull(i) == v) return
        if (!strokeOpen) { undo = (undo + doc).takeLast(64); redo = emptyList(); strokeOpen = true; dirty = true }
        val next = f.copyOf().also { it[i] = v }
        doc = doc.copy(frames = doc.frames.toMutableList().also { it[doc.current] = next })
    }

    // wp:b12-editor: in SELECT mode a tap is a flood-fill pick, not a paint stroke
    fun gridTap(x: Int, y: Int) {
        if (!inCircle(13, x, y)) return
        if (selAction == SelectionMode.SELECT) {
            selection = if (fillTone) floodTone(doc.frame, 13, x, y) else floodShape(doc.frame, 13, x, y)
        } else paint(x, y)
    }
    // /wp:b12-editor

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

    // wp:b12-editor wiring: VIDEO IMPORT (SAF content URI, no storage permission), draft-restore guard
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && stepBucket == null) scope.launch(Dispatchers.IO) {
            val frames = VideoImport.decodeFrames(ctx, uri, importFrames, importThreshold, importDither)
            if (frames.isEmpty()) snackbar.showSnackbar(ctx.getString(R.string.b12_import_failed))
            else {
                push(EditorDoc(frames, 0)); durMs = 200; durList = null
                snackbar.showSnackbar(ctx.getString(R.string.b12_import_done, frames.size))
            }
        }
    }
    LaunchedEffect(Unit) {
        if (glyphId == null && stepBucket == null && chargeBucket == null && copyFromDesignId == null &&
            prefill == null && Settings.autosaveEnabled(ctx) && Settings.editorDraft(ctx) != null)
            restoreDraftOpen = true
    }
    // STL EXPORT: SAF CREATE_DOCUMENT, geometry from the dialog fields (mockup: stl-export)
    val stlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val geo = StlGeometry(stlBase.toDoubleOrNull() ?: 3.0,
                stlPixH.toDoubleOrNull() ?: 2.0, stlPixS.toDoubleOrNull() ?: 2.5)
            val stl = ExportStl.stlFor(doc.frames,
                if (stlCutout) StlMode.CUTOUT else StlMode.RAISED, geo, 13)
            runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(stl.toByteArray()) }
            }
            snackbar.showSnackbar(ctx.getString(R.string.b12_stl_done, ExportStl.triangleCount(doc.frames,
                if (stlCutout) StlMode.CUTOUT else StlMode.RAISED, geo, 13)))
        }
    }
    // /wp:b12-editor wiring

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
        // wp:b15-achievements: one editor save = one design created
        com.jero009.openglyph.achievements.AchievementStore.record(ctx,
            com.jero009.openglyph.achievements.Counter.DESIGNS_CREATED)
        // /wp:b15-achievements
        dirty = false
        Toast.makeText(ctx, R.string.ui_saved, Toast.LENGTH_SHORT).show()
        onBack()
    }

    /** v2.3.3: the DESIGN save keeps the editor alive and offers to share the just-drawn glyph. */
    fun saveDesignAndOfferExport() {
        val saved = name.trim().ifEmpty { "glyph" }
        Settings.addCustomGlyph(ctx, saved, doc.frames, durMs, durList?.takeIf { it.size == doc.frames.size })
        // wp:b15-achievements: the DESIGN save path counts too (it writes the same store)
        com.jero009.openglyph.achievements.AchievementStore.record(ctx,
            com.jero009.openglyph.achievements.Counter.DESIGNS_CREATED)
        // /wp:b15-achievements
        savedForExport = saved
    }

    if (playing) LaunchedEffect(playing, fps, doc.frames.size, playbackMode) {
        // wp:b12-editor: the preview runs the selected playback mode (D4: preview-only) at the FPS row's rate
        val delayMs = (1000 / fps.coerceIn(1, 30)).coerceAtLeast(20)
        while (true) { delay(delayMs.toLong()); playTick++; doc = doc.copy(current = playbackOf(playbackMode, doc.frames.size, playTick)) }
    }
    // wp:b12-editor: autosave (OFF by default, Museum parity) writes a draft doc while on
    LaunchedEffect(autosave, doc, durMs, durList, name) {
        if (autosave) Settings.setEditorDraft(ctx,
            glyphToJson(name.trim().ifEmpty { "draft" }, GLYPH_TYPE_DESIGN, doc.frames, durMs,
                durList?.takeIf { it.size == doc.frames.size }))
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Kicker(stringResource(R.string.editor_kicker))
            // wp:b12-editor: the unsaved-work guard cue (red = live state, the screen's single accent)
            if (dirty) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                androidx.compose.foundation.Canvas(Modifier.size(8.dp)) { drawCircle(SignalRed) }
                Text(stringResource(R.string.b12_unsaved), style = MaterialTheme.typography.labelSmall, color = Dim)
            }
            // /wp:b12-editor
            GhostButton(stringResource(R.string.ui_back), onBack)
        }
        Text(stringResource(R.string.editor_hint), style = MaterialTheme.typography.bodySmall, color = Dim)

        // wp:b12-editor: onion ghosts ride beside the current drawing; in SELECT mode taps flood-pick
        val displayFrame = if (onionOn && !playing)
            onionComposite(doc.frames, doc.current, onionCount, onionOpacity) else doc.frame
        EditorGrid(displayFrame, Modifier.fillMaxWidth().aspectRatio(1f),
            onStrokeStart = { strokeOpen = false }, onPaint = ::gridTap, selection = selection)
        // /wp:b12-editor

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

        // wp:b12-editor wiring: IMPORT rows (video / emoji / raw) landing frames in this document
        if (stepBucket == null) NtCard {
            SectionHeader(stringResource(R.string.b12_import_header))
            NavRow(stringResource(R.string.b12_import_video), sub = stringResource(R.string.b12_import_video_hint),
                onClick = { videoPicker.launch(arrayOf("video/*")) })
            NavRow(stringResource(R.string.b12_import_emoji), sub = stringResource(R.string.b12_import_emoji_hint),
                onClick = { emojiOpen = true })
            NavRow(stringResource(R.string.b12_import_raw), sub = stringResource(R.string.b12_import_raw_hint),
                onClick = { rawOpen = true })
            SliderRow(stringResource(R.string.b12_import_frames), importFrames.toFloat(), 1f..24f,
                valueText = importFrames.toString(), steps = 23) { importFrames = it.roundToInt() }
            SliderRow(stringResource(R.string.b12_import_threshold), importThreshold.toFloat(), 1f..100f,
                valueText = "$importThreshold%", steps = 99) { importThreshold = it.roundToInt() }
            Segmented(listOf(stringResource(R.string.b12_tone_threshold), stringResource(R.string.b12_tone_dither)),
                if (importDither) 1 else 0) { importDither = it == 1 }
        }
        // /wp:b12-editor wiring

        // wp:b12-editor: ONION SKIN / SELECTION / PLAYBACK / SAFEGUARD panels (mockup: b12-editor)
        OnionSkinPanel(onionOn, onionCount, onionOpacity,
            onEnabled = { onionOn = it }, onCount = { onionCount = it }, onOpacity = { onionOpacity = it })
        SelectionPanel(fillTone, selAction, selection,
            onFillTone = { fillTone = it; selection = emptySet() },
            onAction = { selAction = it; if (it == SelectionMode.SELECT) selection = emptySet() },
            onShift = ::shiftSelection, onClear = { selection = emptySet() })
        if (doc.frames.size > 1)
            PlaybackPanel(playbackMode, fps, onMode = { playbackMode = it; playTick = 0 }, onFps = { fps = it })
        SwitchRow(stringResource(R.string.b12_autosave), sub = stringResource(R.string.b12_autosave_sub),
            checked = autosave, onChecked = { on ->
                autosave = on                              // write only on user action (mockup caveat)
                Settings.setAutosaveEnabled(ctx, on)
                if (!on) Settings.setEditorDraft(ctx, null)
            })
        // /wp:b12-editor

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

        // wp:b12-editor wiring: EXPORT STL beside the save pill (mockup: stl-export)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(stringResource(R.string.b12_stl_title), { stlOpen = true }, Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.settings_save), { saveOpen = true }, Modifier.weight(1f))
        }
        // /wp:b12-editor wiring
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

    if (pendingShift != null) AlertDialog(
        // wp:b12-editor: the outside-drop warning (open question 2) - a confirm dialog
        onDismissRequest = { pendingShift = null },
        title = { Text(stringResource(R.string.b12_drop_warning_title), color = White) },
        text = { Text(stringResource(R.string.b12_drop_warning_text), color = Dim) },
        confirmButton = {
            val (dx, dy) = pendingShift!!
            TextButton(onClick = {
                pendingShift = null
                val f = if (selAction == SelectionMode.MOVE) moved(doc.frame, 13, selection, dx, dy)
                        else copied(doc.frame, 13, selection, dx, dy)
                push(EditorDoc(doc.frames.toMutableList().also { it[doc.current] = f }, doc.current))
                selection = emptySet()
            }) { Text(stringResource(R.string.b12_drop_confirm).uppercase(), color = SignalRed) }
        },
        dismissButton = { TextButton(onClick = { pendingShift = null }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )

    // wp:b12-editor wiring: RAW IMPORT paste dialog (A6 codecs parse locally)
    if (rawOpen) AlertDialog(
        onDismissRequest = { rawOpen = false },
        title = { Text(stringResource(R.string.b12_import_raw), color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.b12_import_raw_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
                Segmented(listOf(stringResource(R.string.b12_raw_museum), stringResource(R.string.b12_raw_pixels),
                    stringResource(R.string.b12_raw_frames)), rawFormat) { rawFormat = it }
                OutlinedTextField(value = rawText, onValueChange = { rawText = it },
                    placeholder = { Text(stringResource(R.string.b12_raw_paste), color = Dim) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                        focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val fmt = RawImport.RawFormat.entries[rawFormat]
                when (val r = RawImport.parse(rawText, fmt)) {
                    is RawImport.Result.Ok -> {
                        rawOpen = false
                        push(EditorDoc(r.frames, 0)); durMs = 200; durList = null
                        scope.launch { snackbar.showSnackbar(if (r.warnings.isEmpty()) ctx.getString(R.string.b12_import_done, r.frames.size)
                            else r.warnings.first()) }
                    }
                    RawImport.Result.TooNew -> scope.launch { snackbar.showSnackbar(ctx.getString(R.string.ui_import_too_new)) }
                    RawImport.Result.Failed -> scope.launch { snackbar.showSnackbar(ctx.getString(R.string.b12_raw_failed)) }
                }
            }) { Text(stringResource(R.string.b12_import_apply).uppercase(), color = White) }
        },
        dismissButton = { TextButton(onClick = { rawOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )

    // wp:b12-editor wiring: EMOJI IMPORT paste dialog (rendered to bitmap, thresholded)
    if (emojiOpen) AlertDialog(
        onDismissRequest = { emojiOpen = false },
        title = { Text(stringResource(R.string.b12_import_emoji), color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.b12_emoji_warning), style = MaterialTheme.typography.bodySmall, color = SignalRed)
                OutlinedTextField(value = emojiText, onValueChange = { emojiText = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.b12_emoji_paste), color = Dim) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                        focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val frames = EmojiImport.decodeFrame(emojiText, importThreshold, importDither)
                if (frames.isEmpty()) scope.launch { snackbar.showSnackbar(ctx.getString(R.string.b12_import_failed)) }
                else { emojiOpen = false; push(EditorDoc(frames, 0)); durMs = 200; durList = null }
            }) { Text(stringResource(R.string.b12_import_apply).uppercase(), color = White) }
        },
        dismissButton = { TextButton(onClick = { emojiOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
        containerColor = Surface,
    )

    // wp:b12-editor wiring: STL EXPORT dialog per the mockup (mode + mm geometry + warning)
    if (stlOpen) {
        val geo = StlGeometry(stlBase.toDoubleOrNull() ?: 3.0,
            stlPixH.toDoubleOrNull() ?: 2.0, stlPixS.toDoubleOrNull() ?: 2.5)
        val warn = ExportStl.subMmWarning(geo)
        AlertDialog(
            onDismissRequest = { stlOpen = false },
            title = { Text(stringResource(R.string.b12_stl_title), color = White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.b12_stl_mode_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
                    Segmented(listOf(stringResource(R.string.b12_stl_raised), stringResource(R.string.b12_stl_cutout)),
                        if (stlCutout) 1 else 0) { stlCutout = it == 1 }
                    OutlinedTextField(value = stlBase, onValueChange = { stlBase = it }, singleLine = true,
                        label = { Text(stringResource(R.string.b12_stl_base), color = Dim) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                            focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
                    OutlinedTextField(value = stlPixH, onValueChange = { stlPixH = it }, singleLine = true,
                        label = { Text(stringResource(R.string.b12_stl_pixel_h), color = Dim) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                            focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
                    OutlinedTextField(value = stlPixS, onValueChange = { stlPixS = it }, singleLine = true,
                        label = { Text(stringResource(R.string.b12_stl_pixel_s), color = Dim) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = White, unfocusedTextColor = White, cursorColor = White,
                            focusedBorderColor = Dim, unfocusedBorderColor = Hairline))
                    if (warn != null) Text(warn, style = MaterialTheme.typography.bodySmall, color = SignalRed)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    stlOpen = false
                    stlLauncher.launch(sanitizeFileName(name.trim().ifEmpty { "glyph" }) + ".stl")
                }) { Text(stringResource(R.string.b12_stl_create).uppercase(), color = White) }
            },
            dismissButton = { TextButton(onClick = { stlOpen = false }) { Text(stringResource(R.string.settings_cancel).uppercase(), color = Dim) } },
            containerColor = Surface,
        )
    }

    // wp:b12-editor wiring: RESTORE DRAFT guard - plain cancel discards the draft
    if (restoreDraftOpen) AlertDialog(
        onDismissRequest = { restoreDraftOpen = false; Settings.setEditorDraft(ctx, null) },
        title = { Text(stringResource(R.string.b12_draft_title), color = White) },
        text = { Text(stringResource(R.string.b12_draft_text), color = Dim) },
        confirmButton = {
            TextButton(onClick = {
                restoreDraftOpen = false
                when (val r = Settings.editorDraft(ctx)?.let { parseGlyphJson(it) }) {
                    is GlyphParseResult.Ok -> {
                        push(EditorDoc(r.doc.frames, 0))
                        name = r.doc.name
                        durMs = r.doc.frameDurMs
                        durList = r.doc.frameDurMsList
                    }
                    else -> scope.launch { snackbar.showSnackbar(ctx.getString(R.string.b12_import_failed)) }
                }
            }) { Text(stringResource(R.string.b12_draft_restore).uppercase(), color = White) }
        },
        dismissButton = {
            TextButton(onClick = { restoreDraftOpen = false; Settings.setEditorDraft(ctx, null) }) {
                Text(stringResource(R.string.b12_draft_discard).uppercase(), color = Dim) }
        },
        containerColor = Surface,
    )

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
internal fun EditorGrid(frame: Frame, modifier: Modifier = Modifier, onStrokeStart: () -> Unit, onPaint: (Int, Int) -> Unit,
                        selection: Set<Int> = emptySet()) {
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
            // wp:b12-editor: selected dots wear a hairline ring
            if (y * 13 + x in selection) drawCircle(
                color = SignalRed, radius = cell * 0.42f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
                center = Offset(x * cell + cell / 2, y * cell + cell / 2))
        }
    }
}

// wp:b12-editor
// The WP-B12 upgrade panels per the approved mockup (b12-editor/editor-upgrades): ONION SKIN,
// SELECTION (CS/ST rows + SELECT/MOVE/COPY pills + D-pad shifts) and PLAYBACK (preview-only).

/** ONION SKIN: switch, Frames segmented [1|2|3], Opacity segmented [10%|20%|30%]. */
@Composable
internal fun OnionSkinPanel(enabled: Boolean, count: Int, opacity: Int,
                            onEnabled: (Boolean) -> Unit, onCount: (Int) -> Unit, onOpacity: (Int) -> Unit) {
    NtCard {
        SwitchRow(stringResource(R.string.b12_onion_header), sub = stringResource(R.string.b12_onion_hint),
            checked = enabled, onChecked = onEnabled)
        if (enabled) {
            SectionHeader(stringResource(R.string.b12_onion_frames))
            Segmented(listOf("1", "2", "3"), count - 1) { onCount(it + 1) }
            SectionHeader(stringResource(R.string.b12_onion_opacity))
            Segmented(listOf("10%", "20%", "30%"), opacity / 10 - 1) { onOpacity((it + 1) * 10) }
        }
    }
}

/** SELECTION: CS/ST nav rows, SELECT/MOVE/COPY pills, D-pad shifts when a selection is live. */
@Composable
internal fun SelectionPanel(fillTone: Boolean, action: SelectionMode, selection: Set<Int>,
                            onFillTone: (Boolean) -> Unit, onAction: (SelectionMode) -> Unit,
                            onShift: (Int, Int) -> Unit, onClear: () -> Unit) {
    NtCard {
        Text(stringResource(R.string.b12_selection_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
        NavRow(stringResource(R.string.b12_selection_shape), value = "CS", sub = stringResource(R.string.b12_selection_shape_sub),
            onClick = { onFillTone(false) })
        NavRow(stringResource(R.string.b12_selection_tone), value = "ST", sub = stringResource(R.string.b12_selection_tone_sub),
            onClick = { onFillTone(true) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(listOf(stringResource(R.string.b12_sel_select), stringResource(R.string.b12_sel_move),
                stringResource(R.string.b12_sel_copy)), action.ordinal, Modifier.weight(1f)) { onAction(SelectionMode.entries[it]) }
        }
        if (selection.isNotEmpty() && action != SelectionMode.SELECT) {
            Text("${selection.size}", style = MaterialTheme.typography.labelSmall, color = Dim)
            val arrows = listOf(0 to -1, -1 to 0, 1 to 0, 0 to 1)
            val labels = listOf("↑", "←", "→", "↓")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                arrows.forEachIndexed { i, (dx, dy) ->
                    GhostButton(labels[i], { onShift(dx, dy) }, Modifier.weight(1f))
                }
            }
            GhostButton(stringResource(R.string.settings_cancel), onClear, Modifier.fillMaxWidth())
        }
    }
}

/** PLAYBACK: Loop / Once / Ping-pong / Reverse segmented + FPS slider 1..30 (preview-only, D4). */
@Composable
internal fun PlaybackPanel(mode: PlaybackMode, fps: Int, onMode: (PlaybackMode) -> Unit, onFps: (Int) -> Unit) {
    NtCard {
        Text(stringResource(R.string.b12_playback_hint), style = MaterialTheme.typography.bodySmall, color = Dim)
        Segmented(listOf(stringResource(R.string.b12_playback_loop), stringResource(R.string.b12_playback_once),
            stringResource(R.string.b12_playback_pingpong), stringResource(R.string.b12_playback_reverse)),
            mode.ordinal) { onMode(PlaybackMode.entries[it]) }
        SliderRow(stringResource(R.string.b12_fps), fps.toFloat(), 1f..30f, valueText = fps.toString(), steps = 29) {
            onFps(it.roundToInt())
        }
    }
}
// /wp:b12-editor
