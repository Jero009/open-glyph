package com.jero009.openglyph.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.jero009.openglyph.data.CrashLog
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.games.GameScreen
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.shizuku.ShizukuTool
import com.jero009.openglyph.status.TriggerService
import com.jero009.openglyph.tools.visualizer.VisualizerService

/** Hand-rolled navigation: one activity, a sealed screen and a back stack list. */
sealed class Screen {
    data object Home : Screen()
    data object Gallery : Screen()
    data object Settings : Screen()
    data object Onboarding : Screen()
    data class DesignDetail(val id: String) : Screen()
    data class ToolDetail(val id: String) : Screen()
    data class Game(val id: String) : Screen()

    // wp:b15-achievements
    /** WP-B15: the local achievements screen (counters + bonus designs). */
    data object Achievements : Screen()
    // /wp:b15-achievements

    /** The matrix editor; glyphId null = draw new, otherwise edit a copy of that custom glyph.
     *  copyFrom (v2.3.5) = COPY & EDIT of any design: prefills its frames as a new custom glyph. */
    data class Editor(val glyphId: String?, val copyFrom: String? = null) : Screen()

    /** The matrix editor saving into the volume step icon pack for one bucket (v2.0.2). */
    data class EditorStep(val bucket: Int) : Screen()

    /** The matrix editor saving a NEW glyph into the charging pack for one percent bucket (v2.6),
     *  prefilled from the nearest assigned bucket (volume EditorStep flow, animations allowed).
     *  [packId] (v2.7) targets a named pack (the unplugged one); null = the active charging pack. */
    data class EditorCharge(val bucket: Int, val packId: String? = null) : Screen()

    /** The volume pack manager (v2.1): pack chips + the active pack's step icons. */
    data object Packs : Screen()

    /** The charging pack manager (v2.6): pack chips + per-percent glyph references. */
    data object ChargePacks : Screen()

    /** The v2.1 home pages behind the section cards. */
    data object Tools : Screen()
    data object Toys : Screen()
}

class MainActivity : ComponentActivity() {
    private val notificationsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Persisted last-crash breadcrumb: installed before any UI, drained into the diagnostics
        // ring so Settings shows what killed the previous run (the ring itself dies with the process).
        CrashLog.install(this)
        CrashLog.drain(this)?.let { MatrixController.log("last $it") }
        ShizukuTool.init(packageName)
        // Status/notification-driven tools need the notification channel; ask before any service can start.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            notificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // The app screen holds NO glyph connection: the toy owns it while the AOD shows, and
        // every tool/game connects on demand. A standing app-side session suppresses toy frames.
        setContent { OpenGlyphTheme { AppRoot() } }
    }

    override fun onResume() {
        super.onResume()
        // 2.6.20: opening the app IS the repair. When Nothing OS kills the process and blocks
        // the sticky restart, the volume receiver and the visualizer were gone until the user
        // re-toggled a tool; here the app is visible, so a foreground-service start is allowed.
        TriggerService.update(this)
        VisualizerService.ensureRunning(this)
    }
}

/** Nav stack survives process death/config change: screens are saved as short string keys. */
private val screenSaver = listSaver<SnapshotStateList<Screen>, String>(
    save = { stack -> stack.map { screenKey(it) } },
    restore = { keys -> mutableStateListOf<Screen>().apply { keys.forEach { add(screenFor(it)) } } },
)

private fun screenKey(s: Screen): String = when (s) {
    Screen.Home -> "home"
    Screen.Gallery -> "gallery"
    Screen.Settings -> "settings"
    Screen.Onboarding -> "onboarding"
    Screen.Packs -> "packs"
    Screen.ChargePacks -> "chargepacks"
    Screen.Tools -> "tools"
    Screen.Toys -> "toys"
    // wp:b15-achievements
    Screen.Achievements -> "achievements"
    // /wp:b15-achievements
    is Screen.DesignDetail -> "design:" + s.id
    is Screen.ToolDetail -> "tool:" + s.id
    is Screen.Game -> "game:" + s.id
    is Screen.Editor -> when {
        s.copyFrom != null -> "editor:copy:" + s.copyFrom
        else -> "editor:" + (s.glyphId ?: "new")
    }
    is Screen.EditorStep -> "editor:step:" + s.bucket
    is Screen.EditorCharge -> "editor:charge:" + s.bucket
}

private fun screenFor(key: String): Screen = when {
    key == "home" -> Screen.Home
    key == "gallery" -> Screen.Gallery
    key == "settings" -> Screen.Settings
    key == "onboarding" -> Screen.Onboarding
    key == "packs" -> Screen.Packs
    key == "chargepacks" -> Screen.ChargePacks
    key == "tools" -> Screen.Tools
    key == "toys" -> Screen.Toys
    // wp:b15-achievements
    key == "achievements" -> Screen.Achievements
    // /wp:b15-achievements
    key == "create" -> Screen.Gallery   // pre-v2.2 stacks: the CREATE entry now lives on the AOD page
    key.startsWith("design:") -> Screen.DesignDetail(key.removePrefix("design:"))
    key.startsWith("tool:") -> Screen.ToolDetail(key.removePrefix("tool:"))
    key.startsWith("editor:step:") -> Screen.EditorStep(key.removePrefix("editor:step:").toIntOrNull() ?: 0)
    key.startsWith("editor:charge:") -> Screen.EditorCharge(key.removePrefix("editor:charge:").toIntOrNull() ?: 0)
    key.startsWith("editor:copy:") -> Screen.Editor(null, key.removePrefix("editor:copy:"))
    key.startsWith("editor:") -> Screen.Editor(key.removePrefix("editor:").takeIf { it != "new" })
    else -> Screen.Game(key.removePrefix("game:"))
}

/** Editor destination from a tool's DRAW NEW / step-icon row: "step:<bucket>" -> step pack editor,
 *  "new" -> blank editor, anything else -> editing a copy of that custom glyph. */
private fun editorScreenFor(key: String): Screen = when {
    key.startsWith("step:") -> Screen.EditorStep(key.removePrefix("step:").toIntOrNull() ?: 0)
    key == "new" -> Screen.Editor(null)
    else -> Screen.Editor(key)
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val start = remember { if (Settings.onboardingDone(ctx)) Screen.Home else Screen.Onboarding }
    val stack = rememberSaveable(saver = screenSaver) { mutableStateListOf(start) }

    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }

    when (val s = stack.last()) {
        is Screen.Home -> HomeScreen(
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onOpenAod = { stack.add(Screen.Gallery) },
            onOpenTools = { stack.add(Screen.Tools) },
            onOpenToys = { stack.add(Screen.Toys) },
            onOpenSettings = { stack.add(Screen.Settings) },
        )
        is Screen.Gallery -> GalleryScreen(
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onOpenEditor = { stack.add(Screen.Editor(null)) },
            onOpenPacks = { stack.add(Screen.Packs) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.Settings -> SettingsScreen(
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onOpenTool = { stack.add(Screen.ToolDetail(it)) },
            onOpenEditor = { stack.add(Screen.Editor(it.takeIf { id -> id != "new" })) },
            // wp:b15-achievements
            onOpenAchievements = { stack.add(Screen.Achievements) },
            // /wp:b15-achievements
        )
        is Screen.Onboarding -> OnboardingScreen(onDone = {
            Settings.setOnboardingDone(ctx)
            stack.clear(); stack.add(Screen.Home)
        })
        is Screen.DesignDetail -> DesignDetailScreen(
            id = s.id,
            onSelect = { stack[stack.lastIndex] = Screen.DesignDetail(it) },   // picker stays one level deep
            onEditCopy = { stack.add(Screen.Editor(null, copyFrom = it)) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.ToolDetail -> ToolDetailScreen(
            id = s.id,
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onOpenEditor = { stack.add(editorScreenFor(it)) },
            onOpenChargePacks = { stack.add(Screen.ChargePacks) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.Game -> GameScreen(id = s.id, onExit = { stack.removeAt(stack.lastIndex) })
        is Screen.Editor -> EditorScreen(
            glyphId = s.glyphId,
            copyFromDesignId = s.copyFrom,
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.EditorStep -> EditorScreen(
            glyphId = null,
            stepBucket = s.bucket,
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.EditorCharge -> EditorScreen(
            glyphId = null,
            chargeBucket = s.bucket,
            chargePackId = s.packId,
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.Packs -> PackManagerScreen(
            onOpenEditor = { stack.add(editorScreenFor(it)) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.ChargePacks -> ChargePackScreen(
            onOpenChargeEditor = { bucket, packId -> stack.add(Screen.EditorCharge(bucket, packId)) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.Tools -> ToolsScreen(
            onOpenTool = { stack.add(Screen.ToolDetail(it)) },
            onOpenPacks = { stack.add(Screen.Packs) },
            onOpenChargePacks = { stack.add(Screen.ChargePacks) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.Toys -> ToysScreen(
            onOpenGame = { stack.add(Screen.Game(it)) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        // wp:b15-achievements
        is Screen.Achievements -> com.jero009.openglyph.achievements.AchievementScreen(
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        // /wp:b15-achievements
    }
}
