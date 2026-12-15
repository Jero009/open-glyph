package com.jero009.openglyph.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jero009.openglyph.appmode.AppModeService
import com.jero009.openglyph.matrix.MatrixController
import com.jero009.openglyph.matrix.clockTwoLine
import com.jero009.openglyph.matrix.cornerL
import com.jero009.openglyph.matrix.gradient
import kotlinx.coroutines.delay
import java.util.Calendar

@Composable
fun SpikeScreen() {
    val context = LocalContext.current
    var frame by remember { mutableStateOf<com.jero009.openglyph.matrix.Frame?>(null) }
    var fps by remember { mutableIntStateOf(10) }
    var achieved by remember { mutableStateOf("--") }
    val live = MatrixController.live.value
    val n = MatrixController.matrixLength()

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) startService(context, fps)
    }
    fun start() {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else startService(context, fps)
    }
    fun show(f: com.jero009.openglyph.matrix.Frame) { frame = f; MatrixController.connect(context) { MatrixController.showApp(f) } }

    Column(Modifier.fillMaxSize().background(Black).padding(20.dp)) {
        Text("OPEN GLYPH", color = White, fontSize = 28.sp)
        Text("SPIKE v0.1", color = WindowGrey, fontSize = 12.sp, letterSpacing = 2.sp)
        Text("${Build.MODEL} · 4aPro=${com.nothing.ketchum.Common.is25111p()} · matrix=$n", color = WindowGrey, fontSize = 12.sp)

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MatrixView(live ?: frame, n, Modifier.size(208.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (live != null) "LIVE (service)" else "STATIC", color = WindowGrey, fontSize = 12.sp, letterSpacing = 2.sp)
                Text("$achieved fps", color = White, fontSize = 20.sp)
                Text("last achieved", color = WindowGrey, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { show(cornerL(n)) }) { Text("L-corner") }
            OutlinedButton(onClick = { show(gradient(n)) }) { Text("Gradient") }
            OutlinedButton(onClick = {
                val c = Calendar.getInstance(); show(clockTwoLine(n, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
            }) { Text("Clock") }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 20, 30).forEach { f -> FilterChip(selected = fps == f, onClick = { fps = f }, label = { Text("$f") }) }
            Text("fps", color = WindowGrey, modifier = Modifier.padding(top = 12.dp))
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { start() }, modifier = Modifier.weight(1f)) { Text("Service 10 s") }
            OutlinedButton(onClick = {
                context.stopService(Intent(context, AppModeService::class.java)); MatrixController.closeApp()
            }, modifier = Modifier.weight(1f)) { Text("Stop") }
        }

        Spacer(Modifier.height(20.dp))
        Text("LOG", color = WindowGrey, fontSize = 12.sp, letterSpacing = 2.sp)
        MatrixController.lines.takeLast(8).forEach { Text(it, color = White.copy(alpha = 0.85f), fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
    }

    LaunchedEffect(Unit) {
        while (true) { achieved = AppModeService.lastAchievedFps?.let { "%.1f".format(it) } ?: "--"; delay(500) }
    }
}

private fun startService(context: android.content.Context, fps: Int) {
    val i = Intent(context, AppModeService::class.java).putExtra("fps", fps).putExtra("seconds", 10)
    androidx.core.content.ContextCompat.startForegroundService(context, i)
}
