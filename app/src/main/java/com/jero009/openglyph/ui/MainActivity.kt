package com.jero009.openglyph.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.jero009.openglyph.data.Settings
import com.jero009.openglyph.games.GameScreen
import com.jero009.openglyph.matrix.MatrixController

/** Hand-rolled navigation: one activity, a sealed screen and a back stack list. */
sealed class Screen {
    data object Gallery : Screen()
    data object Settings : Screen()
    data object Onboarding : Screen()
    data class DesignDetail(val id: String) : Screen()
    data class ToolDetail(val id: String) : Screen()
    data class Game(val id: String) : Screen()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        MatrixController.connect(this)
        setContent { OpenGlyphTheme { AppRoot() } }
    }
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val start = remember { if (Settings.onboardingDone(ctx)) Screen.Gallery else Screen.Onboarding }
    val stack = remember { mutableStateListOf(start) }

    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }

    when (val s = stack.last()) {
        is Screen.Gallery -> GalleryScreen(
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onOpenTool = { stack.add(Screen.ToolDetail(it)) },
            onOpenGame = { stack.add(Screen.Game(it)) },
            onOpenSettings = { stack.add(Screen.Settings) },
        )
        is Screen.Settings -> SettingsScreen(
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onOpenTool = { stack.add(Screen.ToolDetail(it)) },
        )
        is Screen.Onboarding -> OnboardingScreen(onDone = {
            Settings.setOnboardingDone(ctx)
            stack.clear(); stack.add(Screen.Gallery)
        })
        is Screen.DesignDetail -> DesignDetailScreen(
            id = s.id,
            onSelect = { stack[stack.lastIndex] = Screen.DesignDetail(it) },   // picker stays one level deep
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.ToolDetail -> ToolDetailScreen(
            id = s.id,
            onOpenDesign = { stack.add(Screen.DesignDetail(it)) },
            onBack = { stack.removeAt(stack.lastIndex) },
        )
        is Screen.Game -> GameScreen(id = s.id, onExit = { stack.removeAt(stack.lastIndex) })
    }
}
