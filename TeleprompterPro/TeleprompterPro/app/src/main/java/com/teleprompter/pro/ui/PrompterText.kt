package com.teleprompter.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import com.teleprompter.pro.app
import com.teleprompter.pro.core.Parsed
import com.teleprompter.pro.core.PrompterController
import com.teleprompter.pro.core.RemoteBus
import com.teleprompter.pro.core.ScriptText
import com.teleprompter.pro.core.VoiceTracker
import com.teleprompter.pro.data.PrompterSettings
import com.teleprompter.pro.data.ScrollMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class LayoutHolder {
    val layouts = HashMap<Int, TextLayoutResult>()
    var lines = 0
    var words = 0
}

/** Metni arka planda ayrıştırır (büyük metinlerde arayüzü dondurmaz). */
@Composable
fun rememberParsed(scriptId: Long): State<Parsed?> {
    val ctx = LocalContext.current
    return produceState<Parsed?>(initialValue = null, scriptId) {
        val body = ctx.app.db.dao().get(scriptId)?.body.orEmpty()
        value = withContext(Dispatchers.Default) { ScriptText.parse(body) }
    }
}

/**
 * Prompter metni. LazyColumn tabanlıdır; bu sayede çok uzun metinlerde bile
 * yükseklik sınırına takılmaz. Sabit hız ve ses kontrollü kaydırma burada çalışır.
 */
@Composable
fun PrompterText(
    parsed: Parsed,
    s: PrompterSettings,
    ctrl: PrompterController,
    bgAlpha: Float,
    modifier: Modifier = Modifier
) {
    val list = rememberLazyListState()
    val holder = remember(parsed, s.fontSize, s.hPadding, s.lineSpacing) { LayoutHolder() }
    var vh by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val linePx = with(density) { (s.fontSize * s.lineSpacing).sp.toPx() }

    // Sabit hız: WPM -> piksel/sn (ölçülen ortalama kelime/satır oranıyla)
    LaunchedEffect(ctrl.playing, ctrl.mode, linePx) {
        if (ctrl.playing && ctrl.mode == ScrollMode.CONSTANT) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = (now - last) / 1_000_000_000f
                last = now
                val wpl = if (holder.lines > 0 && holder.words > 0) holder.words.toFloat() / holder.lines else 4f
                ctrl.carry += linePx * (ctrl.wpm / 60f) / wpl * dt
                val px = ctrl.carry.toInt()
                if (px >= 1) {
                    list.scrollBy(px.toFloat())
                    ctrl.carry -= px
                }
                if (!list.canScrollForward) ctrl.playing = false
            }
        }
    }

    // Ses kontrollü: konuşulan kelimeye göre hedef satıra kaydır
    LaunchedEffect(ctrl.voiceIndex, ctrl.mode, holder, parsed) {
        if (ctrl.mode != ScrollMode.VOICE || parsed.words.isEmpty()) return@LaunchedEffect
        val w = parsed.words[ctrl.voiceIndex.coerceIn(0, parsed.words.lastIndex)]
        val lay = holder.layouts[w.para]
        val off = if (lay != null) lay.getLineTop(lay.getLineForOffset(w.off)).toInt() else 0
        val vis = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == w.para }
        if (vis != null) {
            val delta = (vis.offset + off).toFloat()
            if (kotlin.math.abs(delta) > 1f) {
                list.animateScrollBy(delta, androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            }
        } else {
            list.scrollToItem(w.para, off)
        }
    }

    LaunchedEffect(ctrl.resetTick) {
        ctrl.carry = 0f
        list.scrollToItem(0)
    }

    LaunchedEffect(ctrl.jumpTick) {
        if (ctrl.jumpTick > 0) list.animateScrollBy(ctrl.jumpDir * vh * 0.5f)
    }

    val topPad = with(density) { (vh * 0.33f).toDp() }
    val botPad = with(density) { (vh * 0.67f).toDp() }
    val style = TextStyle(
        color = Color(s.textColor),
        fontSize = s.fontSize.sp,
        lineHeight = (s.fontSize * s.lineSpacing).sp,
        fontWeight = FontWeight.Medium,
        textAlign = if (s.centerText) TextAlign.Center else TextAlign.Start
    )

    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { vh = it.height }
            .graphicsLayer {
                scaleX = if (s.mirrorH) -1f else 1f
                scaleY = if (s.mirrorV) -1f else 1f
            }
            .background(Color(s.bgColor).copy(alpha = bgAlpha))
    ) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = s.hPadding.dp, end = s.hPadding.dp, top = topPad, bottom = botPad)
        ) {
            itemsIndexed(parsed.paras) { i, p ->
                Text(
                    text = p.text.ifEmpty { " " },
                    style = style,
                    onTextLayout = { r ->
                        if (holder.layouts.put(i, r) == null && p.words > 0) {
                            holder.lines += r.lineCount
                            holder.words += p.words
                        }
                    }
                )
            }
        }
        // Okuma çizgisi göstergesi
        Box(
            Modifier
                .offset(y = topPad)
                .width(5.dp)
                .height(with(density) { linePx.toDp() })
                .background(Color(0xFFFF5252).copy(alpha = 0.8f))
        )
    }
}

/** Ses kontrollü modda (ve oynatma açıkken) dinleyiciyi başlatır/durdurur. */
@Composable
fun VoiceScrollEffect(ctrl: PrompterController, parsed: Parsed?, lang: String) {
    val ctx = LocalContext.current
    DisposableEffect(ctrl.mode, ctrl.playing, parsed, lang) {
        var tracker: VoiceTracker? = null
        if (parsed != null && ctrl.mode == ScrollMode.VOICE && ctrl.playing) {
            tracker = VoiceTracker(
                ctx.applicationContext, lang, parsed.words,
                onIndex = { ctrl.voiceIndex = it },
                onStatus = { ctrl.status = it }
            )
            tracker.start(ctrl.voiceIndex)
        } else if (ctrl.mode != ScrollMode.VOICE) {
            ctrl.status = ""
        }
        onDispose { tracker?.stop() }
    }
}

/** Donanım tuşları / Bluetooth kumanda komutlarını denetleyiciye bağlar. */
@Composable
fun RemoteEffect(ctrl: PrompterController) {
    DisposableEffect(Unit) {
        RemoteBus.active = true
        onDispose { RemoteBus.active = false }
    }
    LaunchedEffect(Unit) {
        RemoteBus.events.collect { ctrl.handle(it) }
    }
}
