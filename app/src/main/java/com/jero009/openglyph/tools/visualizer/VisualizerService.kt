package com.jero009.openglyph.tools.visualizer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jero009.openglyph.R
import com.jero009.openglyph.data.CustomGlyph
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.matrix.AppMode
import com.jero009.openglyph.matrix.Frame
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.status.customStyleGlyphId
// wp:a5-stepaside
import com.jero009.openglyph.status.inCallNow
// /wp:a5-stepaside
// wp:b8-lyrics
import com.jero009.openglyph.lyrics.LrcParser
import com.jero009.openglyph.lyrics.LyricsRenderer
import com.jero009.openglyph.lyrics.LyricsStore
// /wp:b8-lyrics
// wp:b9-beat
import com.jero009.openglyph.beat.BeatPlayback
import com.jero009.openglyph.beat.BeatRules
import com.jero009.openglyph.beat.BeatSync
import com.jero009.openglyph.beat.BeatTheme
import com.jero009.openglyph.beat.BeatTrackGap
import com.jero009.openglyph.beat.beatStateFrame
import com.jero009.openglyph.beat.resolveThemeDesign
// /wp:b9-beat
import com.jero009.openglyph.tools.downloads.DownloadListenerService
import kotlin.math.roundToInt

/**
 * Music visualizer on the Glyph: renders 8 Goertzel bands at 15 fps.
 *
 * v2.3.1 lazy mic capture: the recorder (AudioRecord) is open only while music is actually
 * audible - tool enabled, a session playing, playing app on the include list - and is
 * stopped + released otherwise, so Android 12+'s mic indicator only appears while music
 * plays. Starts/stops are debounced ([MicPolicy], [MIC_DEBOUNCE_MS]) so track skips do not
 * flap. In no-mic mode ([Settings.musicNoMic], the v2.3.4 DEFAULT) nothing is ever captured:
 * frames follow the media session synthetically ([frameSource]) and enabling the tool starts
 * the dance with no capture consent at all; mic/projection capture is opt-in from the tool UI
 * (the "Use microphone instead" action stores the choice and restarts the run with the
 * matching capture kind).
 */
class VisualizerService : Service() {
    private lateinit var handler: Handler
    private val thread = HandlerThread("Visualizer").apply { start() }
    private var record: AudioRecord? = null
    private var projection: MediaProjection? = null
    private var lastFrame: Frame? = null
    private var tick = 0
    private var looping = false
    private val samples = ShortArray(WINDOW)
    private var playingPkg: String? = null
    private var sessionsKnown = false // getActiveSessions answered at least once (listener access)
    private var sessionsAt = 0L
    private var glyphCache: Pair<String, CustomGlyph?>? = null
    private var kind = ACTION_PROJECTION // capture kind this run was started with
    private val micPolicy = MicPolicy(MIC_DEBOUNCE_MS)
    private val peak = PeakNormalizer() // rolling-peak scale for the custom glyph level
    // wp:a5-stepaside
    // WP-A5: the persistent step-aside state machine (window survives across ticks) plus the
    // config it was built from, so a mid-run settings change rebuilds it without losing state.
    private var stepAsideCfg: Pair<Long, String>? = null
    private var stepAside = StepAside(StepAside.DEFAULT_STEP_ASIDE_S.toLong(), StepAside.DEFAULT_SCOPE)
    // /wp:a5-stepaside
    // wp:b8-lyrics
    // WP-B8 lyrics override state: the feed snapshot currently loaded into the renderer
    // (keyed by the store's delivery timestamp), the media track title polled alongside
    // the visualizer's session refresh, and this tick's lyrics frame. The A5 step-aside
    // above still gates first - lyrics yield exactly like the visualizer because the
    // override only runs after mayShow() passes.
    private var lyricsCfgAt = -1L
    private var lyricsRenderer: LyricsRenderer? = null
    private var lyricsTrack: String? = null
    private var lyricsTrackAt = 0L
    private var lyricsCurrent: Frame? = null
    // /wp:b8-lyrics
    // wp:b9-beat
    // WP-B9 beat theme state: the rule engine snapshot (rebuilt when the store changes), the
    // media metadata (app/artist/album/title from the same notification-listener sessions),
    // the pause-hold + track-gap state machines and the on-beat detector. Per-tick priority
    // step-aside > lyrics > beat: this block only runs where both yielded above.
    private var beatStoreAt = ""
    private var beatTheme: BeatTheme? = null
    private var beatArtist: String? = null
    private var beatAlbum: String? = null
    private var beatTrack: String? = null
    private var beatMetaAt = 0L
    private var beatPausedAt = -1L
    private var beatWasPlaying = false
    private val beatGap = BeatTrackGap()
    private val beatSync = BeatSync()
    private var beatBatteryAt = 0L
    // /wp:b9-beat
    // wp:b15-achievements
    // WP-B15 show-minute counter: whole minutes of VISUALIZER RUN time (any run kind),
    // flushed to the achievements store once per minute boundary crossed inside the loop.
    private var b15RecordedMinutes = 0L
    // /wp:b15-achievements

    private val loop = object : Runnable {
        override fun run() {
            if (!Settings.toolEnabled(this@VisualizerService, "visualizer")) { stopSelf(); return }
            // wp:b15-achievements: flush whole run minutes at each minute boundary
            val b15Minutes = elapsedMs() / 60000L
            if (b15Minutes > b15RecordedMinutes) {
                com.jero009.openglyph.achievements.AchievementStore.record(this@VisualizerService,
                    com.jero009.openglyph.achievements.Counter.SHOW_MINUTES, b15Minutes - b15RecordedMinutes)
                b15RecordedMinutes = b15Minutes
            }
            // /wp:b15-achievements
            tick++
            val raw = Settings.visualizerStyle(this@VisualizerService)
            val glyphId = customStyleGlyphId(raw)
            val include = Settings.musicIncludeApps(this@VisualizerService)
            val noMic = Settings.musicNoMic(this@VisualizerService)
            // App awareness: polled even with an empty include list - lazy capture needs the
            // playback state. Without listener access sessions are unknown and the run falls
            // back to legacy "assume playing".
            refreshPlayingPackage()
            val musicPlaying = playingPkg != null || !sessionsKnown
            val included = includedOrUnknown(sessionsKnown, include, playingPkg)
            // v2.3.4: a synthetic run (ACTION_SYNTH, the default no-mic flow) renders synthetic
            // frames even when the mic pref flips off mid-run - its FGS type is specialUse, so a
            // real capture restarts the run via the mic/projection start action instead. The
            // no-mic pref alone keeps gating mic/projection runs.
            val synthetic = noMic || kind == ACTION_SYNTH
            // Lazy capture: open/release the recorder only on debounced desired-state changes.
            // Synthetic runs feed toolEnabled=false so the policy never opens (and releases any
            // recorder still open from before the toggle).
            when (micPolicy.evaluate(!synthetic, musicPlaying, included, SystemClock.elapsedRealtime())) {
                MicAction.START_CAPTURE -> { openRecorder(); peak.reset() } // fresh peak statistics per capture
                MicAction.STOP_CAPTURE -> releaseRecorder()
                MicAction.KEEP -> {}
            }
            val source = frameSource(synthetic, musicPlaying, included)
            if (source == FrameSource.SYNTHETIC_PAUSED || source == FrameSource.DARK) {
                // Music stopped: release the matrix entirely so the AOD design returns
                // (a held dark frame would leave the glyph black, Jernej bug 2.3.1).
                AppMode.hold("visualizer", null)
                AppMode.render()
            } else {
                // wp:a5-stepaside
                // WP-A5 visualizer step-aside: while the hold is up, a ringing/in-call state
                // (detected exactly like status/Triggers.kt: telephony call state OR
                // AudioManager MODE_IN_CALL via inCallNow) or a playing alert per scope
                // (Alerts.alertActive(), C2-3) suppresses the hold for vis_step_aside_s so
                // the call/alert glyph can show; the window expires and the visualizer
                // returns. Mic path verified unchanged: RATE stays 22050 Hz 16-bit mono PCM.
                val saS = Settings.visStepAsideS(this@VisualizerService).toLong()
                val saScope = Settings.visStepAsideScope(this@VisualizerService)
                if (stepAsideCfg != saS to saScope) {
                    stepAsideCfg = saS to saScope
                    stepAside = StepAside(saS, saScope)
                }
                val callActive = runCatching {
                    inCallNow(
                        getSystemService(android.telephony.TelephonyManager::class.java)?.callState
                            != android.telephony.TelephonyManager.CALL_STATE_IDLE,
                        getSystemService(android.media.AudioManager::class.java)?.mode ?: 0,
                        android.media.AudioManager.MODE_IN_CALL,
                    )
                }.getOrDefault(false)
                if (!stepAside.mayShow(SystemClock.elapsedRealtime(), callActive,
                        com.jero009.openglyph.alerts.Alerts.alertActive())) {
                    AppMode.hold("visualizer", null) // yield so the call/alert glyph renders
                    AppMode.render()
                    handler.postDelayed(this, 1000L / FPS)
                    return
                }
                // /wp:a5-stepaside
                lastFrame = when (source) {
                    FrameSource.CAPTURED -> capturedFrame(raw, glyphId)
                    FrameSource.SYNTHETIC_PLAYING -> playingFrame(raw, glyphId)
                    else -> darkFrame()
                }
                // wp:b8-lyrics
                // WP-B8: while lyrics are active (master switch + a live feed) and the
                // playing media track matches the feed's track, the visualizer hold shows
                // lyric frames instead of visualizer frames. A null lyrics frame (gap or
                // overshoot) releases the hold, so the chosen design shows through.
                if (lyricsTakeOver()) {
                    AppMode.hold("visualizer", null)
                    lyricsCurrent?.let { f -> AppMode.hold("visualizer") { f } }
                    AppMode.render()
                    handler.postDelayed(this, 1000L / FPS)
                    return
                }
                // /wp:b8-lyrics
                // wp:b9-beat
                // WP-B9: a matching rule's theme replaces the visualizer frame (priority
                // step-aside > lyrics > beat). No rule matched, or the state stands down ->
                // null and the default look below runs untouched, so the existing 5 styles
                // keep working. Paused/Nothing never push a dark frame: they render their
                // look (within the pause hold) or stand down (hold released).
                val beatFrame = beatFrame(source, musicPlaying)
                if (beatFrame != null) {
                    AppMode.hold("visualizer", null)
                    AppMode.hold("visualizer") { beatFrame }
                    AppMode.render()
                    handler.postDelayed(this, 1000L / FPS)
                    return
                }
                // /wp:b9-beat
                AppMode.hold("visualizer", null)
                AppMode.hold("visualizer") { lastFrame }
                AppMode.render()
            }
            handler.postDelayed(this, 1000L / FPS)
        }
    }

    /** Overall band level 0..255 driving the custom glyph animation. */
    private fun IntArray.overallLevel(): Int = average().roundToInt().coerceIn(0, 255)

    private fun darkFrame(): Frame = Frame(GRID * GRID)

    /** The frame from this tick's captured audio (no-op read while the recorder is closed). */
    private fun capturedFrame(raw: String, glyphId: String?): Frame {
        record?.let { rec -> runCatching { rec.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING) } }
        val levels = bands(samples)
        // v2.3.4: the custom glyph level is normalized against a rolling peak so real band
        // levels (bottom of 0..255) still sweep the glyph's full frame range.
        return when {
            glyphId != null -> customFrame(glyph(glyphId)?.frames.orEmpty(), peak.update(levels.overallLevel())) ?: darkFrame()
            else -> visualizerFrame(raw, levels, tick)
        }
    }

    /** No-mic playback: the chosen style animates from a synthetic level, not the audio. */
    private fun playingFrame(raw: String, glyphId: String?): Frame {
        if (glyphId != null) {
            val g = glyph(glyphId)
            return customNoMicFrame(g?.frames.orEmpty(), elapsedMs(), g?.frameDurMs?.toLong() ?: NO_MIC_DEFAULT_FRAME_MS)
                ?: darkFrame()
        }
        return visualizerFrame(raw, syntheticLevels(tick), tick)
    }

    /** No-mic (and released-capture) idle: static frame at level 0 for custom, dim static for built-ins. */
    private fun pausedFrame(raw: String, glyphId: String?): Frame {
        if (glyphId != null) return customNoMicFrame(glyph(glyphId)?.frames.orEmpty(), 0, playing = false) ?: darkFrame()
        return visualizerFrame(raw, syntheticPausedLevels(), 0)
    }

    /** Wall-clock within the run at 15 fps; drives the synthetic cycle/pulse timing. */
    private fun elapsedMs(): Long = tick * 1000L / FPS

    /** The picked glyph, cached per raw store version (decoding every tick would re-parse hex). */
    private fun glyph(id: String): CustomGlyph? {
        val store = Settings.customGlyphStore(this)
        glyphCache?.takeIf { it.first == store }?.let { return it.second }
        val g = Settings.customGlyphs(this).firstOrNull { it.id == id }
        glyphCache = store to g
        return g
    }

    /** The package of the app playing right now, via the app's notification listener binding
     *  (DownloadListenerService) + MediaSessionManager; throttled; [sessionsKnown] false without
     *  listener access. */
    private fun refreshPlayingPackage() {
        val now = SystemClock.elapsedRealtime()
        if (now - sessionsAt < SESSION_THROTTLE_MS) return
        sessionsAt = now
        runCatching {
            val msm = getSystemService(MediaSessionManager::class.java) ?: return@runCatching
            val sessions = msm.getActiveSessions(ComponentName(this, DownloadListenerService::class.java))
            sessionsKnown = true
            playingPkg = playingPackage(sessions.map { it.packageName to (it.playbackState?.state ?: 0) })
        }
    }

    // wp:b8-lyrics
    /** True when WP-B8 lyrics replace the visualizer this tick; updates [lyricsCurrent]. */
    private fun lyricsTakeOver(): Boolean {
        if (!runCatching { LyricsStore.enabled(this) }.getOrDefault(false)) {
            if (lyricsRenderer != null) MatrixController.log("lyrics: switch off, visualizer returns")
            lyricsRenderer = null; lyricsCurrent = null
            return false
        }
        val feedAt = runCatching { LyricsStore.feedAtMs(this) }.getOrDefault(-1L)
        if (feedAt < 0) { // no feed / cleared by a `clear` broadcast: the visualizer returns
            lyricsRenderer = null; lyricsCurrent = null
            return false
        }
        if (lyricsCfgAt != feedAt) {
            lyricsCfgAt = feedAt
            val feedTrack = runCatching { LyricsStore.feedTrack(this) }.getOrNull()
            val lrc = runCatching { LyricsStore.feedLrc(this) }.getOrNull().orEmpty()
            val parsed = runCatching { LrcParser.parse(lrc) }.getOrNull()
            lyricsRenderer = LyricsRenderer(parsed, fallbackTitle = feedTrack)
            MatrixController.log("lyrics: active (track=$feedTrack lines=${parsed?.lines?.size ?: 0})")
        }
        val renderer = lyricsRenderer ?: return false
        val media = refreshLyricsTrack() ?: return false // nothing playing: no match
        val feedTrack = runCatching { LyricsStore.feedTrack(this) }.getOrNull()
        if (feedTrack != null && !media.equals(feedTrack, ignoreCase = true)) return false
        val offset = runCatching { LyricsStore.feedOffsetMs(this) }.getOrDefault(0L)
        lyricsCurrent = renderer.frameAt(SystemClock.elapsedRealtime() - feedAt + offset)
        return true
    }

    /** The playing session's track title (same session manager as [refreshPlayingPackage], throttled). */
    private fun refreshLyricsTrack(): String? {
        val now = SystemClock.elapsedRealtime()
        if (now - lyricsTrackAt < SESSION_THROTTLE_MS) return lyricsTrack
        lyricsTrackAt = now
        runCatching {
            val msm = getSystemService(MediaSessionManager::class.java) ?: return@runCatching
            val sessions = msm.getActiveSessions(ComponentName(this, DownloadListenerService::class.java))
            val pkg = playingPackage(sessions.map { it.packageName to (it.playbackState?.state ?: 0) }) ?: return@runCatching
            lyricsTrack = runCatching {
                sessions.firstOrNull { it.packageName == pkg }?.metadata
                    ?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
            }.getOrNull()
        }
        return lyricsTrack
    }
    // /wp:b8-lyrics

    // wp:b9-beat
    /**
     * WP-B9: the frame this tick's beat theme shows, or null = no rule matched / the state
     * stands down (the default visualizer look runs). State resolution: PLAYING while the
     * media session plays OR within the 3 s track-change blind gap; PAUSED during the pause
     * hold window; NOTHING otherwise. Paused/Nothing render their design (never a dark
     * frame) or return null. Beat's own tool-path low-battery floor stops the run entirely
     * below the level (checked ~every 30 s).
     */
    private fun beatFrame(source: FrameSource, musicPlaying: Boolean): Frame? {
        val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        if (now - beatBatteryAt > BEAT_BATTERY_CHECK_MS) {
            beatBatteryAt = now
            val floor = Settings.beatLowBatteryFloor(this)
            val level = runCatching {
                getSystemService(android.os.BatteryManager::class.java)
                    ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            }.getOrDefault(-1)
            if (level in 1 until floor) {
                MatrixController.log("beat: battery $level% below floor $floor%, stopping")
                stopSelf()
                return null
            }
        }
        // (BEAT_BATTERY_CHECK_MS = 30_000L, see the companion)
        val track = refreshBeatMetadata()
        val playing = (source == FrameSource.CAPTURED || source == FrameSource.SYNTHETIC_PLAYING) && musicPlaying
        val gap = beatGap.blind(track, now) // arms only on a track CHANGE, never first sight
        val holdMs = Settings.beatPauseHoldMs(this)
        if (playing || gap) { beatPausedAt = -1L; beatWasPlaying = true }
        else if (beatWasPlaying) { beatPausedAt = now; beatWasPlaying = false } // the pause began this tick
        val state = when {
            playing || gap -> BeatPlayback.PLAYING
            beatPausedAt >= 0 && holdMs > 0 && now - beatPausedAt < holdMs -> BeatPlayback.PAUSED
            else -> BeatPlayback.NOTHING
        }
        val glyphs = Settings.customGlyphs(this)
        val theme = BeatRules.resolve(beatRules(), playingPkg, beatArtist, beatAlbum) { id ->
            glyphs.any { it.id == id }
        } ?: return null
        return when (state) {
            BeatPlayback.PLAYING -> {
                // on-the-beat pulse: only when the theme asks for it AND beat sync is on AND
                // a capture is open (the existing mic path; synthetic runs have no audio)
                var pulseLevel: Int? = null
                if (theme.pulse && Settings.beatSyncEnabled(this) && record != null) {
                    pulseLevel = if (beatSync.feed(bands(samples))) 255 else 60
                }
                beatStateFrame(resolveThemeDesign(theme, BeatPlayback.PLAYING, glyphs),
                    BeatPlayback.PLAYING, elapsedMs(), theme.speed, pulseLevel)
            }
            BeatPlayback.PAUSED -> {
                val held = Settings.beatPauseHoldMs(this) > 0 && beatPausedAt >= 0 &&
                    now - beatPausedAt < Settings.beatPauseHoldMs(this)
                if (held) beatStateFrame(resolveThemeDesign(theme, BeatPlayback.PAUSED, glyphs),
                    BeatPlayback.PAUSED, 0, theme.speed, null) else null
            }
            else -> beatStateFrame(resolveThemeDesign(theme, BeatPlayback.NOTHING, glyphs),
                BeatPlayback.NOTHING, 0, theme.speed, null)
        }
    }

    /** The current rules (read per tick; the codec is a cheap string split). */
    private fun beatRules(): List<com.jero009.openglyph.beat.BeatRule> =
        runCatching { com.jero009.openglyph.beat.BeatStore.rules(this) }.getOrDefault(emptyList())

    /** Artist/album/title of the playing session (same MediaSessionManager as the app poll). */
    private fun refreshBeatMetadata(): String? {
        val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        if (now - beatMetaAt < SESSION_THROTTLE_MS) return beatTrack
        beatMetaAt = now
        runCatching {
            val msm = getSystemService(MediaSessionManager::class.java) ?: return@runCatching
            val sessions = msm.getActiveSessions(ComponentName(this, DownloadListenerService::class.java))
            val pkg = playingPackage(sessions.map { it.packageName to (it.playbackState?.state ?: 0) })
                ?: return@runCatching
            val md = sessions.firstOrNull { it.packageName == pkg }?.metadata ?: return@runCatching
            beatArtist = runCatching {
                md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
            }.getOrNull() ?: beatArtist
            beatAlbum = runCatching { md.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM) }.getOrNull()
                ?: beatAlbum
            beatTrack = runCatching { md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) }.getOrNull()
                ?: beatTrack
        }
        return beatTrack
    }
    // /wp:b9-beat

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(thread.looper)
        RUNNING = true
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Open Glyph", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        // 2.6.20: a sticky restart (null intent: the system rebuilt us after a process death)
        // comes back as the synthetic run. Before, it skipped startForeground() (no notification,
        // no foreground protection) and stopSelf()d in the capture modes, so the music glyph
        // stayed dark until the tool page was reopened.
        kind = runKind(action)
        val noMic = Settings.musicNoMic(this)
        if (!noMic && kind == ACTION_MIC && ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) { stopSelf(); return START_NOT_STICKY }
        // Every start re-declares the FGS with the type matching what this run does: mic capture,
        // projection capture, or a purely synthetic no-mic run that never touches the recorder.
        startForeground(ID, note(), when {
            noMic || kind == ACTION_SYNTH -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            kind == ACTION_MIC -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        })
        val started = when {
            noMic || kind == ACTION_SYNTH -> true // synthetic run: no recorder at startup, the policy keeps it that way
            kind == ACTION_MIC -> startMic()
            else -> startCapture()
        }
        if (started) {
            if (!looping) {
                looping = true
                handler.post(loop)
            }
        } else if (!looping) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    /** Opens the recorder per this run's kind: projection capture reuses the held MediaProjection
     *  (consent is one-shot), everything else takes the mic fallback. */
    private fun openRecorder(): Boolean = if (kind == ACTION_PROJECTION) startCapture() else startMic()

    /** System audio capture via the user-approved MediaProjection consent result; the projection
     *  is created once per consent and kept across lazy stop/start cycles. */
    private fun startCapture(): Boolean = runCatching {
        if (projection == null) {
            val code = pendingResultCode
            val data = pendingData ?: return false
            val pm = getSystemService(MediaProjectionManager::class.java) ?: return false
            val p = pm.getMediaProjection(code, data) ?: return false
            pendingData = null
            projection = p
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, handler)
            MatrixController.log("visualizer: system audio projection")
        }
        val capture = AudioPlaybackCaptureConfiguration.Builder(projection!!)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        runCatching { record?.stop() }
        record?.release()
        record = null   // a failed build below must not leave a released recorder behind
        record = audioRecordBuilder().setAudioPlaybackCaptureConfig(capture).build()?.also { it.startRecording() }
        MatrixController.log("visualizer: capture open")
        true
    }.getOrDefault(false)

    /** Mic fallback after RECORD_AUDIO. */
    private fun startMic(): Boolean = runCatching {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) return false
        runCatching { record?.stop() }
        record?.release()
        record = null   // a failed build below must not leave a released recorder behind
        record = audioRecordBuilder()
            .setAudioSource(android.media.MediaRecorder.AudioSource.MIC).build()?.also { it.startRecording() }
        MatrixController.log("visualizer: microphone capture")
        true
    }.getOrDefault(false)

    /** Stops and releases the recorder - the Android 12+ mic indicator clears here. The
     *  MediaProjection (when held) stays alive so lazy capture can resume without new consent. */
    private fun releaseRecorder() {
        // stop and release are guarded separately: a stop() on a recorder that never started
        // recording throws and used to skip release(), leaking the AudioRecord (and keeping
        // Android 12+'s mic indicator lit)
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        samples.fill(0)
        peak.reset()
        MatrixController.log("visualizer: capture released")
    }

    private fun audioRecordBuilder() = AudioRecord.Builder()
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
        .setBufferSizeInBytes(WINDOW * 2 * 4)

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        looping = false
        RUNNING = false
        releaseRecorder()
        runCatching { projection?.stop() }
        projection = null
        AppMode.hold("visualizer", null)
        MatrixController.closeApp()
        TriggerService.update(this)
        thread.quitSafely()
        super.onDestroy()
    }

    private fun note(): Notification {
        val stop = PendingIntent.getService(this, 3,
            Intent(this, VisualizerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.media_visualizer_notification))
            .setOngoing(true)
            .addAction(0, getString(R.string.media_visualizer_stop), stop)
            .build()
    }

    companion object {
        const val CHANNEL = "open_glyph"
        const val ID = 3
        const val ACTION_PROJECTION = "com.jero009.openglyph.visualizer.PROJECTION"
        const val ACTION_MIC = "com.jero009.openglyph.visualizer.MIC"
        const val ACTION_SYNTH = "com.jero009.openglyph.visualizer.SYNTH"
        const val ACTION_STOP = "com.jero009.openglyph.visualizer.STOP"
        const val RATE = 22050
        const val FPS = 15
        const val WINDOW = 2048 // ~93 ms at 22.05 kHz
        const val GRID = 13
        const val SESSION_THROTTLE_MS = 500L // MediaSessionManager poll rate; matches the mic debounce
        // wp:b9-beat
        const val BEAT_BATTERY_CHECK_MS = 30_000L // beat's tool-path low-battery floor poll rate
        // /wp:b9-beat

        /** True while the service is up in any run kind (set in onCreate/onDestroy). */
        @Volatile var RUNNING = false

        private var pendingResultCode = 0
        private var pendingData: Intent? = null

        /** Starts the visualizer when the tool is enabled but the service is not up. Nothing OS
         *  kills the process and can block the sticky restart; before 2.6.20 only re-toggling the
         *  tool brought it back. Called from the activity's onResume, where a foreground-service
         *  start is allowed. A projection start in flight (consent just granted) is left alone. */
        fun ensureRunning(ctx: Context) {
            if (RUNNING || pendingData != null) return
            if (!runCatching { Settings.toolEnabled(ctx, "visualizer") }.getOrDefault(false)) return
            val mic = !Settings.musicNoMic(ctx) &&
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            runCatching { if (mic) startMic(ctx) else startSynthetic(ctx) }
        }

        /** The UI obtains [resultCode]/[data] with MediaProjectionConfig + rememberLauncherForActivityResult. */
        fun start(ctx: Context, resultCode: Int, data: Intent) {
            pendingResultCode = resultCode
            pendingData = data
            ContextCompat.startForegroundService(ctx, Intent(ctx, VisualizerService::class.java).setAction(ACTION_PROJECTION))
        }

        fun startMic(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, VisualizerService::class.java).setAction(ACTION_MIC))

        /** Starts a no-mic run: media-session-driven synthetic frames, no capture at all. */
        fun startSynthetic(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, VisualizerService::class.java).setAction(ACTION_SYNTH))
    }
}

/** Pure (JVM tested): the capture kind a start command runs with. A null action is the sticky
 *  restart after a process death: the projection consent died with the process and a mic FGS
 *  must not re-declare itself from the background, so it comes back as the synthetic run. */
internal fun runKind(action: String?): String = action ?: VisualizerService.ACTION_SYNTH
