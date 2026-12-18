package com.teleprompter.pro.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.teleprompter.pro.app
import com.teleprompter.pro.core.PrompterController
import com.teleprompter.pro.data.ScrollMode
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrompterScreen(scriptId: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val s by app.settings.state.collectAsState()
    val up: SettingsUpdate = { f -> app.settings.update(f) }
    val parsed by rememberParsed(scriptId)
    val ctrl = remember { PrompterController(s.wpm, s.mode) }
    val audioGate = rememberAudioGate()
    val view = LocalView.current

    var showControls by remember { mutableStateOf(true) }
    var showSheet by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Ayarlar <-> denetleyici senkronu (hız / mod)
    LaunchedEffect(s.wpm) { if (ctrl.wpm != s.wpm) ctrl.wpm = s.wpm }
    LaunchedEffect(s.mode) { ctrl.mode = s.mode }
    LaunchedEffect(ctrl.wpm) {
        delay(300)
        if (app.settings.state.value.wpm != ctrl.wpm) up { it.copy(wpm = ctrl.wpm) }
    }
    LaunchedEffect(Unit) {
        if (s.mode == ScrollMode.VOICE) audioGate { }
    }

    fun togglePlay() {
        if (!ctrl.playing && ctrl.mode == ScrollMode.VOICE) audioGate { ctrl.playing = true }
        else ctrl.toggle()
    }

    RemoteEffect(ctrl)
    VoiceScrollEffect(ctrl, parsed, s.voiceLang)
    BackHandler { onBack() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { togglePlay() }
                )
            }
    ) {
        parsed?.let { PrompterText(it, s, ctrl, s.bgAlpha, Modifier.fillMaxSize()) }

        if (showControls) {
            // Üst çubuk
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White) }
                Text(
                    text = if (ctrl.mode == ScrollMode.VOICE) (ctrl.status.ifEmpty { "Ses kontrollü" }) else "Sabit hız",
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    up { it.copy(mode = if (it.mode == ScrollMode.VOICE) ScrollMode.CONSTANT else ScrollMode.VOICE) }
                }) {
                    Icon(
                        if (s.mode == ScrollMode.VOICE) Icons.Default.Mic else Icons.Default.Speed,
                        "Kaydırma modu",
                        tint = if (s.mode == ScrollMode.VOICE) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
                IconButton(onClick = { showSheet = true }) { Icon(Icons.Default.Tune, "Ayarlar", tint = Color.White) }
            }

            // Alt çubuk
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { ctrl.reset() }) { Icon(Icons.Default.Replay, "Başa sar", tint = Color.White) }
                IconButton(onClick = { ctrl.slower() }) { Icon(Icons.Default.Remove, "Yavaşlat", tint = Color.White) }
                FilledIconButton(onClick = { togglePlay() }) {
                    Icon(if (ctrl.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat / duraklat")
                }
                IconButton(onClick = { ctrl.faster() }) { Icon(Icons.Default.Add, "Hızlandır", tint = Color.White) }
                Text("${ctrl.wpm}\nWPM", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    if (showSheet) {
        ModalBottomSheet(onDismissRequest = { showSheet = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                ScrollSection(s, up)
                ReadingSection(s, up)
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}
