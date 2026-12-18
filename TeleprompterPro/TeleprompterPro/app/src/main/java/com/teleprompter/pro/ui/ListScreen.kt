package com.teleprompter.pro.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.teleprompter.pro.app
import com.teleprompter.pro.core.ScriptText
import com.teleprompter.pro.data.ScriptFolder
import com.teleprompter.pro.data.ScriptItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bir Uri'deki .txt dosyasını okur; (başlık, metin) döndürür. */
suspend fun readTextFile(ctx: Context, uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
    var name = "İçe aktarılan metin"
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) name = c.getString(idx).orEmpty().removeSuffix(".txt").ifBlank { name }
        }
    }
    val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    name to text.removePrefix("\uFEFF")
}

fun readClipboard(ctx: Context): String? {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(onOpen: (Long) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val dao = ctx.app.db.dao()
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var folderId by remember { mutableStateOf<Long?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var newFolderDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ScriptItem?>(null) }
    var deleteFolderDialog by remember { mutableStateOf(false) }

    val items by remember(query, folderId) { dao.observe(folderId, query) }.collectAsState(initial = emptyList())
    val folders by dao.folders().collectAsState(initial = emptyList())

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val (title, text) = readTextFile(ctx, uri)
            val id = dao.save(0, title, text, folderId)
            onOpen(id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Metinlerim") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) query = "" }) {
                        Icon(Icons.Default.Search, "Ara")
                    }
                    IconButton(onClick = {
                        val clip = readClipboard(ctx)
                        if (!clip.isNullOrBlank()) scope.launch {
                            val title = clip.lineSequence().firstOrNull { it.isNotBlank() }?.take(40) ?: "Panodan"
                            onOpen(dao.save(0, title, clip, folderId))
                        }
                    }) { Icon(Icons.Default.ContentPaste, "Panodan yeni metin") }
                    IconButton(onClick = { importLauncher.launch(arrayOf("text/plain")) }) {
                        Icon(Icons.Default.FileOpen, ".txt içe aktar")
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Ayarlar") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onOpen(0L) }) { Icon(Icons.Default.Add, "Yeni metin") }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (showSearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Başlık veya metinde ara") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                )
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = folderId == null, onClick = { folderId = null }, label = { Text("Tümü") })
                folders.forEach { f ->
                    FilterChip(selected = folderId == f.id, onClick = { folderId = f.id }, label = { Text(f.name) })
                }
                IconButton(onClick = { newFolderDialog = true }) { Icon(Icons.Default.CreateNewFolder, "Klasör ekle") }
                if (folderId != null) {
                    IconButton(onClick = { deleteFolderDialog = true }) { Icon(Icons.Default.Delete, "Klasörü sil") }
                }
            }

            if (items.isEmpty()) {
                Text(
                    "Henüz metin yok. + ile yeni metin ekle, panodan yapıştır veya .txt içe aktar.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }

            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
            ) {
                items(items, key = { it.id }) { it ->
                    val wpm = ctx.app.settings.state.value.wpm
                    Card(
                        Modifier.fillMaxWidth().clickable { onOpen(it.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(it.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    it.preview.replace('\n', ' '),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "${it.wordCount} kelime • ~${ScriptText.formatTime(ScriptText.readingSeconds(it.wordCount, wpm))}",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            IconButton(onClick = { deleteTarget = it }) { Icon(Icons.Default.Delete, "Sil") }
                        }
                    }
                }
            }
        }
    }

    if (newFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newFolderDialog = false },
            title = { Text("Yeni klasör") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Klasör adı") }) },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) scope.launch { folderId = dao.insertFolder(ScriptFolder(name = name.trim())) }
                    newFolderDialog = false
                }) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { newFolderDialog = false }) { Text("Vazgeç") } }
        )
    }

    deleteTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Metin silinsin mi?") },
            text = { Text("“${t.title}” kalıcı olarak silinecek.") },
            confirmButton = { TextButton(onClick = { scope.launch { dao.delete(t.id) }; deleteTarget = null }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Vazgeç") } }
        )
    }

    if (deleteFolderDialog) {
        AlertDialog(
            onDismissRequest = { deleteFolderDialog = false },
            title = { Text("Klasör silinsin mi?") },
            text = { Text("Klasördeki metinler silinmez, “Tümü” altında kalır.") },
            confirmButton = {
                TextButton(onClick = {
                    val id = folderId
                    if (id != null) scope.launch { dao.removeFolder(id) }
                    folderId = null
                    deleteFolderDialog = false
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { deleteFolderDialog = false }) { Text("Vazgeç") } }
        )
    }
}
