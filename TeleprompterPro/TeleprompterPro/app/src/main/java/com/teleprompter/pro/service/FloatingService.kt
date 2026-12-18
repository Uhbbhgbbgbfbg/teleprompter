package com.teleprompter.pro.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.teleprompter.pro.R
import com.teleprompter.pro.app
import com.teleprompter.pro.core.Parsed
import com.teleprompter.pro.core.PrompterController
import com.teleprompter.pro.core.ScriptText
import com.teleprompter.pro.data.ScrollMode
import com.teleprompter.pro.data.SettingsStore
import com.teleprompter.pro.ui.PrompterText
import com.teleprompter.pro.ui.TpTheme
import com.teleprompter.pro.ui.VoiceScrollEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Diğer uygulamaların üzerinde (Instagram, TikTok, Zoom, kamera…) çalışan kayan prompter penceresi.
 * Sürükleme ve yeniden boyutlandırma, ham dokunma koordinatları (rawX/rawY) ile yapılır.
 */
class FloatingService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    companion object {
        const val EXTRA_ID = "script_id"
        const val ACTION_STOP = "com.teleprompter.pro.STOP_FLOAT"
        private const val CHANNEL = "tp_float"
        private const val NOTIF_ID = 4242
        private const val HEADER_DP = 36
        private const val CONTROLS_DP = 44
    }

    private val ssc = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    private lateinit var wm: WindowManager
    private var root: FrameLayout? = null
    private lateinit var lp: WindowManager.LayoutParams
    private var parsed by mutableStateOf<Parsed?>(null)
    private var ctrl: PrompterController? = null

    override fun onCreate() {
        ssc.performRestore(null)
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Kayan prompter", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        val id = intent?.getLongExtra(EXTRA_ID, 0L) ?: 0L
        if (id == 0L || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        removeOverlay()
        showOverlay(id)
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val stopPi = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Kayan prompter açık")
            .setContentText("Diğer uygulamaların üzerinde çalışıyor")
            .setOngoing(true)
            .addAction(0, "Kapat", stopPi)
            .build()
        if (Build.VERSION.SDK_INT >= 30) {
            ServiceCompat.startForeground(this, NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun showOverlay(scriptId: Long) {
        val store = app.settings
        val s0 = store.state.value
        val c = PrompterController(s0.wpm, s0.mode)
        ctrl = c
        parsed = null

        lifecycleScope.launch {
            val body = withContext(Dispatchers.IO) { app.db.dao().get(scriptId)?.body.orEmpty() }
            parsed = withContext(Dispatchers.Default) { ScriptText.parse(body) }
        }

        lp = WindowManager.LayoutParams(
            s0.floatW, s0.floatH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = s0.floatX
            y = s0.floatY
        }

        val frame = FrameLayout(this)
        val cv = ComposeView(this).apply {
            setContent {
                TpTheme {
                    FloatingContent(
                        parsed = parsed,
                        ctrl = c,
                        store = store,
                        controlsHeight = CONTROLS_DP,
                        headerHeight = HEADER_DP,
                        onClose = { stopSelf() }
                    )
                }
            }
        }
        frame.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Sürükleme şeridi (başlık çubuğunun üstünde, kapat düğmesini boş bırakır)
        val dragView = View(this)
        dragView.setOnTouchListener(moveListener())
        frame.addView(
            dragView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HEADER_DP)).apply { rightMargin = dp(48) }
        )

        // Yeniden boyutlandırma tutamacı (gövdenin sağ alt köşesi)
        val resizeView = View(this)
        resizeView.setOnTouchListener(resizeListener())
        frame.addView(
            resizeView,
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = dp(CONTROLS_DP) }
        )

        for (v in listOf<View>(frame, cv)) {
            v.setViewTreeLifecycleOwner(this)
            v.setViewTreeSavedStateRegistryOwner(this)
            v.setViewTreeViewModelStoreOwner(this)
        }

        root = frame
        wm.addView(frame, lp)
    }

    private fun moveListener(): View.OnTouchListener {
        var sx = 0f
        var sy = 0f
        var wx = 0
        var wy = 0
        return View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; wx = lp.x; wy = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = wx + (e.rawX - sx).toInt()
                    lp.y = wy + (e.rawY - sy).toInt()
                    root?.let { wm.updateViewLayout(it, lp) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveGeometry()
                    true
                }
                else -> false
            }
        }
    }

    private fun resizeListener(): View.OnTouchListener {
        var sx = 0f
        var sy = 0f
        var w0 = 0
        var h0 = 0
        return View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; w0 = lp.width; h0 = lp.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.width = (w0 + (e.rawX - sx).toInt()).coerceAtLeast(dp(160))
                    lp.height = (h0 + (e.rawY - sy).toInt()).coerceAtLeast(dp(140))
                    root?.let { wm.updateViewLayout(it, lp) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveGeometry()
                    true
                }
                else -> false
            }
        }
    }

    private fun saveGeometry() {
        app.settings.update { it.copy(floatX = lp.x, floatY = lp.y, floatW = lp.width, floatH = lp.height) }
    }

    private fun removeOverlay() {
        root?.let { r ->
            (r.getChildAt(0) as? ComposeView)?.disposeComposition()
            runCatching { wm.removeView(r) }
        }
        root = null
    }

    override fun onDestroy() {
        ctrl?.playing = false
        removeOverlay()
        viewModelStore.clear()
        super.onDestroy()
    }
}

@Composable
private fun FloatingContent(
    parsed: Parsed?,
    ctrl: PrompterController,
    store: SettingsStore,
    controlsHeight: Int,
    headerHeight: Int,
    onClose: () -> Unit
) {
    val s by store.state.collectAsState()
    val barColor = Color(0xFF161616).copy(alpha = s.floatAlpha.coerceAtLeast(0.6f))

    LaunchedEffect(s.wpm) { if (ctrl.wpm != s.wpm) ctrl.wpm = s.wpm }
    LaunchedEffect(s.mode) { ctrl.mode = s.mode }
    LaunchedEffect(ctrl.wpm) {
        delay(400)
        if (store.state.value.wpm != ctrl.wpm) store.update { it.copy(wpm = ctrl.wpm) }
    }
    VoiceScrollEffect(ctrl, parsed, s.voiceLang)

    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))) {
        // Başlık çubuğu (sürükleme şeridi bunun üstüne yerleştirilir)
        Row(
            Modifier.fillMaxWidth().height(headerHeight.dp).background(barColor),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "⠿  Sürükle" + if (ctrl.mode == ScrollMode.VOICE && ctrl.status.isNotEmpty()) "  •  ${ctrl.status}" else "",
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(start = 10.dp)
            )
            IconButton(onClick = onClose, modifier = Modifier.size(headerHeight.dp)) {
                Icon(Icons.Default.Close, "Kapat", tint = Color.White)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (parsed != null) {
                PrompterText(parsed, s, ctrl, s.floatAlpha, Modifier.fillMaxSize())
            } else {
                Text("Yükleniyor…", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            Text(
                "⤡",
                color = Color.White,
                fontSize = 22.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp)
            )
        }

        // Denetim çubuğu
        Row(
            Modifier.fillMaxWidth().height(controlsHeight.dp).background(barColor).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { ctrl.reset() }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Replay, "Başa", tint = Color.White) }
            IconButton(onClick = { ctrl.slower() }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Remove, "Yavaş", tint = Color.White) }
            IconButton(onClick = { ctrl.toggle() }, modifier = Modifier.size(44.dp)) {
                Icon(if (ctrl.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { ctrl.faster() }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Add, "Hızlı", tint = Color.White) }
            Text("${ctrl.wpm}", color = Color.White, fontSize = 13.sp)
            IconButton(
                onClick = { store.update { it.copy(mode = if (it.mode == ScrollMode.VOICE) ScrollMode.CONSTANT else ScrollMode.VOICE) } },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    if (s.mode == ScrollMode.VOICE) Icons.Default.Mic else Icons.Default.Speed, "Mod",
                    tint = if (s.mode == ScrollMode.VOICE) MaterialTheme.colorScheme.primary else Color.White
                )
            }
            Tiny("A−") { store.update { it.copy(fontSize = (it.fontSize - 4f).coerceAtLeast(16f)) } }
            Tiny("A+") { store.update { it.copy(fontSize = (it.fontSize + 4f).coerceAtMost(120f)) } }
            Tiny("◐−") { store.update { it.copy(floatAlpha = (it.floatAlpha - 0.1f).coerceAtLeast(0.1f)) } }
            Tiny("◐+") { store.update { it.copy(floatAlpha = (it.floatAlpha + 0.1f).coerceAtMost(1f)) } }
        }
    }
}

@Composable
private fun Tiny(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        fontSize = 15.sp,
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 10.dp, vertical = 8.dp)
    )
}
