package com.teleprompter.pro.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.provider.MediaStore
import android.util.Range
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.teleprompter.pro.app
import com.teleprompter.pro.core.AudioBus
import com.teleprompter.pro.core.AudioTee
import com.teleprompter.pro.core.PrompterController
import com.teleprompter.pro.core.ScriptText
import com.teleprompter.pro.data.ScrollMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class RecState { IDLE, COUNTDOWN, RECORDING, PAUSED }

@SuppressLint("MissingPermission", "DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(scriptId: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity() as ComponentActivity
    val app = ctx.app
    val s by app.settings.state.collectAsState()
    val up: SettingsUpdate = { f -> app.settings.update(f) }
    val scope = rememberCoroutineScope()
    val parsed by rememberParsed(scriptId)
    val ctrl = remember { PrompterController(s.wpm, s.mode) }
    val view = LocalView.current

    var granted by remember {
        mutableStateOf(ctx.hasPermission(Manifest.permission.CAMERA) && ctx.hasPermission(Manifest.permission.RECORD_AUDIO))
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r.values.all { it }
    }
    LaunchedEffect(Unit) {
        if (!granted) permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    val pv = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var rec by remember { mutableStateOf(RecState.IDLE) }
    var countdown by remember { mutableIntStateOf(0) }
    var elapsedNs by remember { mutableLongStateOf(0L) }
    var camError by remember { mutableStateOf<String?>(null) }
    var showPrompter by remember { mutableStateOf(true) }
    var showSheet by remember { mutableStateOf(false) }
    var countdownJob by remember { mutableStateOf<Job?>(null) }
    var tee by remember { mutableStateOf<AudioTee?>(null) }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        AudioBus.external = true
        onDispose {
            AudioBus.external = false
            tee?.stop()
            view.keepScreenOn = false
            runCatching { recording?.stop() }
            runCatching { provider?.unbindAll() }
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(s.wpm) { if (ctrl.wpm != s.wpm) ctrl.wpm = s.wpm }
    LaunchedEffect(s.mode) { ctrl.mode = s.mode }
    LaunchedEffect(ctrl.wpm) {
        delay(300)
        if (app.settings.state.value.wpm != ctrl.wpm) up { it.copy(wpm = ctrl.wpm) }
    }

    // Kamera bağlama: kamera yönü, yönlendirme, çözünürlük veya FPS değişince yeniden bağlanır
    LaunchedEffect(granted, s.frontCamera, s.quality, s.fps, s.landscape) {
        if (!granted || rec != RecState.IDLE) return@LaunchedEffect
        activity.requestedOrientation =
            if (s.landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        delay(450)

        val p = ProcessCameraProvider.getInstance(ctx).awaitFuture(ctx)
        provider = p
        val rot = activity.windowManager.defaultDisplay.rotation
        val qualities = when (s.quality) {
            "max" -> listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
            "fhd" -> listOf(Quality.FHD, Quality.HD, Quality.SD)
            else -> listOf(Quality.HD, Quality.SD)
        }

        fun newVideoCapture(withFps: Boolean): VideoCapture<Recorder> {
            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.fromOrderedList(qualities, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
                )
                .build()
            val b = VideoCapture.Builder(recorder).setTargetRotation(rot)
            if (withFps) b.setTargetFrameRate(Range(s.fps, s.fps))
            return b.build()
        }

        fun newPreview(): Preview =
            Preview.Builder().setTargetRotation(rot).build().also { it.setSurfaceProvider(pv.surfaceProvider) }

        var selector = CameraSelector.Builder()
            .requireLensFacing(if (s.frontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
            .build()
        if (!runCatching { p.hasCamera(selector) }.getOrDefault(false)) selector = CameraSelector.DEFAULT_BACK_CAMERA

        try {
            val vc = newVideoCapture(true)
            p.unbindAll()
            p.bindToLifecycle(activity, selector, newPreview(), vc)
            videoCapture = vc
            camError = null
        } catch (e: Exception) {
            try {
                val vc = newVideoCapture(false)
                p.unbindAll()
                p.bindToLifecycle(activity, selector, newPreview(), vc)
                videoCapture = vc
                camError = null
            } catch (e2: Exception) {
                camError = e2.message ?: "Kamera açılamadı"
            }
        }
    }

    fun beginRecording() {
        val vc = videoCapture
        if (vc == null) {
            rec = RecState.IDLE
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val vFile = File(ctx.cacheDir, "v_$stamp.mp4")
        val aFile = File(ctx.cacheDir, "a_$stamp.m4a")
        val opts = FileOutputOptions.Builder(vFile).build()
        val t = AudioTee(aFile)
        recording = vc.output
            .prepareRecording(ctx, opts)
            .start(ContextCompat.getMainExecutor(ctx)) { ev ->
                when (ev) {
                    is VideoRecordEvent.Status -> elapsedNs = ev.recordingStats.recordedDurationNanos
                    is VideoRecordEvent.Finalize -> {
                        rec = RecState.IDLE
                        recording = null
                        ctrl.playing = false
                        elapsedNs = 0L
                        val err = ev.hasError() && !vFile.exists()
                        scope.launch {
                            val msg = withContext(Dispatchers.IO) {
                                t.stop()
                                if (err) { vFile.delete(); aFile.delete(); "Kayıt hatası (${ev.error})" }
                                else runCatching { AudioTee.mergeToGallery(ctx, vFile, aFile, "TP_$stamp") }
                                    .fold({ "Galeriye kaydedildi (Movies/Teleprompter)" }, { "Birleştirme hatası: ${it.message}" })
                            }
                            if (tee === t) tee = null
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                    else -> {}
                }
            }
        t.start()
        tee = t
        rec = RecState.RECORDING
        ctrl.reset()
        ctrl.playing = true
    }

    fun startSequence() {
        if (videoCapture == null || rec != RecState.IDLE) return
        countdownJob = scope.launch {
            if (s.countdown) {
                rec = RecState.COUNTDOWN
                for (i in 3 downTo 1) {
                    countdown = i
                    delay(1000)
                }
                countdown = 0
            }
            beginRecording()
        }
    }

    fun stopAll() {
        if (rec == RecState.COUNTDOWN) {
            countdownJob?.cancel()
            countdown = 0
            rec = RecState.IDLE
        } else {
            recording?.stop()
        }
        ctrl.playing = false
    }

    fun pauseOrResume() {
        if (rec == RecState.RECORDING) {
            recording?.pause()
            tee?.paused = true
            rec = RecState.PAUSED
            ctrl.playing = false
        } else if (rec == RecState.PAUSED) {
            recording?.resume()
            tee?.paused = false
            rec = RecState.RECORDING
            ctrl.playing = true
        }
    }

    RemoteEffect(ctrl)
    VoiceScrollEffect(ctrl, parsed, s.voiceLang)
    BackHandler { if (rec != RecState.IDLE) stopAll() else onBack() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { pv }, modifier = Modifier.fillMaxSize())

        if (showPrompter) {
            parsed?.let {
                PrompterText(
                    it, s, ctrl, s.bgAlpha.coerceAtMost(0.8f),
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(if (s.landscape) 0.5f else 0.4f)
                )
            }
        }

        if (s.grid || s.eyeLine) {
            Canvas(Modifier.fillMaxSize()) {
                if (s.grid) {
                    val c = Color.White.copy(alpha = 0.3f)
                    for (i in 1..2) {
                        drawLine(c, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1.dp.toPx())
                        drawLine(c, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1.dp.toPx())
                    }
                }
                if (s.eyeLine) {
                    val y = size.height * (if (s.landscape) 0.2f else 0.14f)
                    val c = Color(0xFF69F0AE)
                    drawLine(c, Offset(size.width * 0.3f, y), Offset(size.width * 0.7f, y), 2.dp.toPx())
                    drawCircle(c, 14.dp.toPx(), Offset(size.width / 2f, y), style = Stroke(2.dp.toPx()))
                }
            }
        }

        // Üst bilgi
        Row(
            Modifier.align(Alignment.TopStart).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (rec != RecState.IDLE) stopAll() else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White)
            }
            if (rec == RecState.RECORDING || rec == RecState.PAUSED) {
                Text(
                    (if (rec == RecState.PAUSED) "⏸ " else "● ") + ScriptText.formatTime((elapsedNs / 1_000_000_000L).toInt()),
                    color = Color(0xFFFF5252),
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (countdown > 0) {
            Text(
                countdown.toString(),
                color = Color.White,
                fontSize = 140.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (!granted) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Kamera ve mikrofon izni gerekli", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                }) { Text("İzin ver") }
            }
        }
        camError?.let {
            Text("Kamera hatası: $it", color = Color(0xFFFF8A80), modifier = Modifier.align(Alignment.Center).padding(24.dp))
        }

        // Alt kontrol paneli
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    up { it.copy(mode = if (it.mode == ScrollMode.VOICE) ScrollMode.CONSTANT else ScrollMode.VOICE) }
                }) {
                    Icon(
                        if (s.mode == ScrollMode.VOICE) Icons.Default.Mic else Icons.Default.Speed,
                        "Kaydırma modu",
                        tint = if (s.mode == ScrollMode.VOICE) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
                Slider(
                    value = ctrl.wpm.toFloat(),
                    onValueChange = { ctrl.wpm = it.roundToInt() },
                    valueRange = 20f..400f,
                    modifier = Modifier.weight(1f)
                )
                Text("${ctrl.wpm} WPM", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showSheet = true }) { Icon(Icons.Default.Tune, "Ayarlar", tint = Color.White) }
                IconButton(
                    enabled = rec == RecState.IDLE,
                    onClick = { up { it.copy(frontCamera = !it.frontCamera) } }
                ) { Icon(Icons.Default.Cameraswitch, "Kamera çevir", tint = Color.White) }

                when (rec) {
                    RecState.IDLE -> Box(
                        Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(8.dp)
                            .background(Color(0xFFE53935), CircleShape)
                            .clickable { startSequence() }
                    )
                    RecState.COUNTDOWN -> FilledIconButton(
                        onClick = { stopAll() },
                        modifier = Modifier.size(64.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFE53935))
                    ) { Icon(Icons.Default.Stop, "İptal") }
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledIconButton(onClick = { pauseOrResume() }, modifier = Modifier.size(56.dp)) {
                            Icon(if (rec == RecState.PAUSED) Icons.Default.PlayArrow else Icons.Default.Pause, "Duraklat / devam")
                        }
                        FilledIconButton(
                            onClick = { stopAll() },
                            modifier = Modifier.size(64.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFE53935))
                        ) { Icon(Icons.Default.Stop, "Durdur") }
                    }
                }

                IconButton(
                    enabled = rec == RecState.IDLE,
                    onClick = { up { it.copy(landscape = !it.landscape) } }
                ) { Icon(Icons.Default.ScreenRotation, "Dikey / yatay", tint = Color.White) }
                IconButton(onClick = { showPrompter = !showPrompter }) {
                    Icon(
                        Icons.Default.TextFields, "Prompter göster/gizle",
                        tint = if (showPrompter) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
            }
        }
    }

    if (showSheet) {
        ModalBottomSheet(onDismissRequest = { showSheet = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                CameraSection(s, rec == RecState.IDLE, up)
                ScrollSection(s, up)
                ReadingSection(s, up)
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}
