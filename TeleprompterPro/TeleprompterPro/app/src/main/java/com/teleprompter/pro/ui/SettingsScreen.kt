package com.teleprompter.pro.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.teleprompter.pro.app

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val s by app.settings.state.collectAsState()
    val up: SettingsUpdate = { f -> app.settings.update(f) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ayarlar") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            ScrollSection(s, up)
            ReadingSection(s, up)
            CameraSection(s, true, up)
            FloatSection(s, up)

            SectionTitle("Kumanda ve tuşlar")
            Text(
                "Prompter ve kayıt ekranında:\n" +
                    "• Ses Aç / ↑ : hızlandır\n" +
                    "• Ses Kıs / ↓ : yavaşlat\n" +
                    "• Boşluk, Enter, Oynat/Duraklat, kulaklık tuşu : başlat / duraklat\n" +
                    "• Page Down / → : yarım ekran ileri\n" +
                    "• Page Up / ← : yarım ekran geri\n" +
                    "• Home : başa sar\n" +
                    "Bluetooth klavye, sunum kumandası ve medya tuşları desteklenir.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(48.dp))
        }
    }
}
