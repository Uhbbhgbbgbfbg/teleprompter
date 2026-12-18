package com.teleprompter.pro.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors

private val Context.tpStore by preferencesDataStore(name = "tp_settings")

/**
 * Ayarların bellekteki tek doğruluk kaynağı (state) + DataStore'a sıralı yazma.
 * Slider gibi sık değişen kontroller anında yansır, yazma arka planda yapılır.
 */
class SettingsStore(private val ctx: Context) {

    private val writer = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + writer)

    val state = MutableStateFlow(PrompterSettings())

    init {
        state.value = runBlocking { read(ctx.tpStore.data.first()) }
    }

    fun update(f: (PrompterSettings) -> PrompterSettings) {
        val n = state.updateAndGet(f)
        scope.launch { ctx.tpStore.edit { write(it, n) } }
    }

    private object K {
        val fontSize = floatPreferencesKey("fontSize")
        val lineSpacing = floatPreferencesKey("lineSpacing")
        val textColor = intPreferencesKey("textColor")
        val bgColor = intPreferencesKey("bgColor")
        val bgAlpha = floatPreferencesKey("bgAlpha")
        val hPadding = floatPreferencesKey("hPadding")
        val centerText = booleanPreferencesKey("centerText")
        val mirrorH = booleanPreferencesKey("mirrorH")
        val mirrorV = booleanPreferencesKey("mirrorV")
        val wpm = intPreferencesKey("wpm")
        val mode = stringPreferencesKey("mode")
        val voiceLang = stringPreferencesKey("voiceLang")
        val floatAlpha = floatPreferencesKey("floatAlpha")
        val floatW = intPreferencesKey("floatW")
        val floatH = intPreferencesKey("floatH")
        val floatX = intPreferencesKey("floatX")
        val floatY = intPreferencesKey("floatY")
        val frontCamera = booleanPreferencesKey("frontCamera")
        val landscape = booleanPreferencesKey("landscape")
        val quality = stringPreferencesKey("quality")
        val fps = intPreferencesKey("fps")
        val grid = booleanPreferencesKey("grid")
        val eyeLine = booleanPreferencesKey("eyeLine")
        val countdown = booleanPreferencesKey("countdown")
    }

    private fun read(p: Preferences): PrompterSettings {
        val d = PrompterSettings()
        return PrompterSettings(
            fontSize = p[K.fontSize] ?: d.fontSize,
            lineSpacing = p[K.lineSpacing] ?: d.lineSpacing,
            textColor = p[K.textColor] ?: d.textColor,
            bgColor = p[K.bgColor] ?: d.bgColor,
            bgAlpha = p[K.bgAlpha] ?: d.bgAlpha,
            hPadding = p[K.hPadding] ?: d.hPadding,
            centerText = p[K.centerText] ?: d.centerText,
            mirrorH = p[K.mirrorH] ?: d.mirrorH,
            mirrorV = p[K.mirrorV] ?: d.mirrorV,
            wpm = p[K.wpm] ?: d.wpm,
            mode = p[K.mode]?.let { runCatching { ScrollMode.valueOf(it) }.getOrNull() } ?: d.mode,
            voiceLang = p[K.voiceLang] ?: d.voiceLang,
            floatAlpha = p[K.floatAlpha] ?: d.floatAlpha,
            floatW = p[K.floatW] ?: d.floatW,
            floatH = p[K.floatH] ?: d.floatH,
            floatX = p[K.floatX] ?: d.floatX,
            floatY = p[K.floatY] ?: d.floatY,
            frontCamera = p[K.frontCamera] ?: d.frontCamera,
            landscape = p[K.landscape] ?: d.landscape,
            quality = p[K.quality] ?: d.quality,
            fps = p[K.fps] ?: d.fps,
            grid = p[K.grid] ?: d.grid,
            eyeLine = p[K.eyeLine] ?: d.eyeLine,
            countdown = p[K.countdown] ?: d.countdown
        )
    }

    private fun write(p: MutablePreferences, s: PrompterSettings) {
        p[K.fontSize] = s.fontSize
        p[K.lineSpacing] = s.lineSpacing
        p[K.textColor] = s.textColor
        p[K.bgColor] = s.bgColor
        p[K.bgAlpha] = s.bgAlpha
        p[K.hPadding] = s.hPadding
        p[K.centerText] = s.centerText
        p[K.mirrorH] = s.mirrorH
        p[K.mirrorV] = s.mirrorV
        p[K.wpm] = s.wpm
        p[K.mode] = s.mode.name
        p[K.voiceLang] = s.voiceLang
        p[K.floatAlpha] = s.floatAlpha
        p[K.floatW] = s.floatW
        p[K.floatH] = s.floatH
        p[K.floatX] = s.floatX
        p[K.floatY] = s.floatY
        p[K.frontCamera] = s.frontCamera
        p[K.landscape] = s.landscape
        p[K.quality] = s.quality
        p[K.fps] = s.fps
        p[K.grid] = s.grid
        p[K.eyeLine] = s.eyeLine
        p[K.countdown] = s.countdown
    }
}
