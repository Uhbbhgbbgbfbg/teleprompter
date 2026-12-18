package com.teleprompter.pro.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.teleprompter.pro.data.PrompterSettings
import com.teleprompter.pro.data.ScrollMode
import kotlin.math.roundToInt

typealias SettingsUpdate = ((PrompterSettings) -> PrompterSettings) -> Unit

@Composable
fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
fun ColorRow(label: String, colors: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            colors.forEach { c ->
                Column(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(
                            BorderStroke(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color.Gray),
                            CircleShape
                        )
                        .clickable { onPick(c) }
                ) {}
            }
        }
    }
}

@Composable
fun ChoiceRow(label: String, options: List<Pair<String, String>>, selected: String, enabled: Boolean = true, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (key, text) ->
                FilterChip(
                    selected = key == selected,
                    enabled = enabled,
                    onClick = { onPick(key) },
                    label = { Text(text) }
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
}

val TextColors = listOf(
    0xFFFFFFFF.toInt(), 0xFFFFEB3B.toInt(), 0xFF69F0AE.toInt(), 0xFF80DEEA.toInt(),
    0xFFFFAB40.toInt(), 0xFFFF8A80.toInt(), 0xFFB0BEC5.toInt(), 0xFF000000.toInt()
)
val BgColors = listOf(
    0xFF000000.toInt(), 0xFF121212.toInt(), 0xFF0D1B2A.toInt(), 0xFF1B2A1B.toInt(),
    0xFF2A1B1B.toInt(), 0xFF37474F.toInt(), 0xFFFFF8E1.toInt(), 0xFFFFFFFF.toInt()
)

@Composable
fun ReadingSection(s: PrompterSettings, up: SettingsUpdate) {
    SectionTitle("Okuma ve görünüm")
    SliderRow("Yazı boyutu", s.fontSize, 16f..120f, "${s.fontSize.roundToInt()} sp") { v -> up { it.copy(fontSize = v) } }
    SliderRow("Satır aralığı", s.lineSpacing, 1f..2.4f, "x${"%.2f".format(s.lineSpacing)}") { v -> up { it.copy(lineSpacing = v) } }
    SliderRow("Kenar boşluğu (daraltma)", s.hPadding, 0f..140f, "${s.hPadding.roundToInt()} dp") { v -> up { it.copy(hPadding = v) } }
    SliderRow("Arka plan opaklığı", s.bgAlpha, 0.05f..1f, "%${(s.bgAlpha * 100).roundToInt()}") { v -> up { it.copy(bgAlpha = v) } }
    ColorRow("Metin rengi", TextColors, s.textColor) { c -> up { it.copy(textColor = c) } }
    ColorRow("Arka plan rengi", BgColors, s.bgColor) { c -> up { it.copy(bgColor = c) } }
    SwitchRow("Metni ortala", s.centerText) { v -> up { it.copy(centerText = v) } }
    SwitchRow("Ayna modu (yatay)", s.mirrorH) { v -> up { it.copy(mirrorH = v) } }
    SwitchRow("Ayna modu (dikey)", s.mirrorV) { v -> up { it.copy(mirrorV = v) } }
}

@Composable
fun ScrollSection(s: PrompterSettings, up: SettingsUpdate) {
    SectionTitle("Kaydırma")
    ChoiceRow(
        "Kaydırma motoru",
        listOf(ScrollMode.CONSTANT.name to "Sabit hız", ScrollMode.VOICE.name to "Ses kontrollü"),
        s.mode.name
    ) { k -> up { it.copy(mode = ScrollMode.valueOf(k)) } }
    SliderRow("Hız", s.wpm.toFloat(), 20f..400f, "${s.wpm} WPM") { v -> up { it.copy(wpm = v.roundToInt()) } }
    ChoiceRow("Konuşma dili", listOf("tr-TR" to "Türkçe", "en-US" to "English"), s.voiceLang) { k -> up { it.copy(voiceLang = k) } }
}

@Composable
fun CameraSection(s: PrompterSettings, enabled: Boolean, up: SettingsUpdate) {
    SectionTitle("Kamera")
    ChoiceRow("Kamera", listOf("front" to "Ön", "back" to "Arka"), if (s.frontCamera) "front" else "back", enabled) { k -> up { it.copy(frontCamera = k == "front") } }
    ChoiceRow("Yönlendirme", listOf("p" to "Dikey 9:16", "l" to "Yatay 16:9"), if (s.landscape) "l" else "p", enabled) { k -> up { it.copy(landscape = k == "l") } }
    ChoiceRow("Çözünürlük", listOf("max" to "En yüksek (4K/1080p)", "fhd" to "1080p", "hd" to "720p"), s.quality, enabled) { k -> up { it.copy(quality = k) } }
    ChoiceRow("Kare hızı", listOf("30" to "30 FPS", "60" to "60 FPS"), s.fps.toString(), enabled) { k -> up { it.copy(fps = k.toInt()) } }
    SwitchRow("Kılavuz çizgileri (grid)", s.grid) { v -> up { it.copy(grid = v) } }
    SwitchRow("Göz hizası işareti", s.eyeLine) { v -> up { it.copy(eyeLine = v) } }
    SwitchRow("3-2-1 geri sayım", s.countdown) { v -> up { it.copy(countdown = v) } }
}

@Composable
fun FloatSection(s: PrompterSettings, up: SettingsUpdate) {
    SectionTitle("Kayan pencere")
    SliderRow("Pencere şeffaflığı (opaklık)", s.floatAlpha, 0.1f..1f, "%${(s.floatAlpha * 100).roundToInt()}") { v -> up { it.copy(floatAlpha = v) } }
    SliderRow("Pencere genişliği", s.floatW.toFloat(), 360f..1600f, "${s.floatW} px") { v -> up { it.copy(floatW = v.roundToInt()) } }
    SliderRow("Pencere yüksekliği", s.floatH.toFloat(), 300f..1800f, "${s.floatH} px") { v -> up { it.copy(floatH = v.roundToInt()) } }
}
