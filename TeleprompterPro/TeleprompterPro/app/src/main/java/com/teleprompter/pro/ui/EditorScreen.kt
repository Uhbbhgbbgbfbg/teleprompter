package com.teleprompter.pro.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.teleprompter.pro.app
import com.teleprompter.pro.core.ScriptText
import com.teleprompter.pro.data.ScriptDao
import com.teleprompter.pro.service.FloatingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EditorScreen(
    scriptId: Long,
    onBack: () -> Unit,
    onPrompter: (Long) -> Unit,
    onRecord: (Long) -> Unit
) {
    val ctx = LocalContext.current
    val app = ctx.app
    val dao = app.db.dao()
    val scope = rememberCoroutineScope()
    val settings by app.settings.state.collectAsState()
    val folders by dao.folders().collectAsState(initial = emptyList())

    var id by remember { mutableLongStateOf(scriptId) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<Long?>(null) }
    var loaded by remember { mutableStateOf(scriptId == 0L) }

    LaunchedEffect(scriptId) {
        if (scriptId != 0L) {
            dao.get(scriptId)?.let { title = it.title; body = it.body; folder = it.folderId }
            loaded = true
        }
    }

    // Yazarken otomatik kaydet (gecikmeli)
    LaunchedEffect(title, body, folder, loaded) {
        if (!loaded) return@LaunchedEffect
        delay(700)
        if (title.isNotBlank() || body.isNotBlank()) id = dao.save(id, title, body, folder)
    }

    // Ekrandan çıkarken bekleyen değişikliği kaybetme
    val latest = rememberUpdatedState(Triple(title, body, folder))
    val latestId = rememberUpdatedState(id)
    val latestLoaded = rememberUpdatedState(loaded)
    DisposableEffect(Unit) {
        onDispose {
            val (t, b, f) = latest.value
            if (latestLoaded.value && (t.isNotBlank() || b.isNotBlank())) {
                app.appScope.launch { dao.save(latestId.value, t, b, f) }
            }
        }
    }

    suspend fun saveNow(): Long {
        id = dao.save(id, title, body, folder)
        return id
    }

    fun requireText(): Boolean {
        if (body.isBlank()) {
            Toast.makeText(ctx, "Önce metin yaz veya yapıştır", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val (t, text) = readTextFile(ctx, uri)
            if (title.isBlank()) title = t
            body = if (body.isBlank()) text else body + "\n" + text
        }
    }

    // Kayan pencere: overlay izni + mikrofon izni (ses takibi / FGS) + servis başlatma
    val audioGate = rememberAudioGate()
    fun startFloating() {
        if (!requireText()) return
        if (!Settings.canDrawOverlays(ctx)) {
            Toast.makeText(ctx, "“Diğer uygulamaların üzerinde göster” iznini ver", Toast.LENGTH_LONG).show()
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        audioGate {
            scope.launch {
                val sid = saveNow()
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, FloatingService::class.java).putExtra(FloatingService.EXTRA_ID, sid)
                )
                ctx.findActivity()?.moveTaskToBack(true)
            }
        }
    }

    BackHandler { onBack() }

    val wordCount by remember { derivedStateOf { ScriptDao.countWords(body) } }
    val seconds = ScriptText.readingSeconds(wordCount, settings.wpm)

    Column(Modifier.fillMaxSize().imePadding().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                placeholder = { Text("Başlık") },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = folder == null, onClick = { folder = null }, label = { Text("Klasörsüz") })
            folders.forEach { f ->
                FilterChip(selected = folder == f.id, onClick = { folder = f.id }, label = { Text(f.name) })
            }
        }

        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            placeholder = { Text("Metnini buraya yaz, yapıştır veya .txt içe aktar…") },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )

        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$wordCount kelime • ~${ScriptText.formatTime(seconds)} (${settings.wpm} WPM)",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
            Row {
                IconButton(onClick = {
                    readClipboard(ctx)?.let { clip -> body = if (body.isBlank()) clip else body + "\n" + clip }
                }) { Icon(Icons.Default.ContentPaste, "Panodan yapıştır") }
                IconButton(onClick = { importLauncher.launch(arrayOf("text/plain")) }) {
                    Icon(Icons.Default.FileOpen, ".txt içe aktar")
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = { if (requireText()) scope.launch { onPrompter(saveNow()) } },
                label = { Text("Prompter") },
                leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                modifier = Modifier.weight(1f)
            )
            AssistChip(
                onClick = { if (requireText()) scope.launch { onRecord(saveNow()) } },
                label = { Text("Kayıt") },
                leadingIcon = { Icon(Icons.Default.Videocam, null) },
                modifier = Modifier.weight(1f)
            )
            AssistChip(
                onClick = { startFloating() },
                label = { Text("Kayan") },
                leadingIcon = { Icon(Icons.Default.PictureInPicture, null) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
