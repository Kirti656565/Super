package com.jinda.photostudio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.editor.SettingsClipboard
import com.jinda.photostudio.render.Batch
import com.jinda.photostudio.render.ExportOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun HomeScreen(store: ProjectStore, onOpen: (String) -> Unit, onCollage: () -> Unit) {
    val scope = rememberCoroutineScope()
    var ids by remember { mutableStateOf(store.list()) }
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var progress by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun refresh() { ids = store.list(); version++ }
    LaunchedEffect(Unit) { refresh() }

    fun openPhotos() {
        scope.launch(Dispatchers.IO) {
            val files = Dialogs.openImages(true)
            if (files.isEmpty()) return@launch
            progress = "Importing…"
            val made = files.mapNotNull { store.importFile(it) }
            progress = null
            withContext(Dispatchers.Main) {
                refresh()
                if (made.isEmpty()) message = "Couldn't open that photo (supported: JPG, PNG, BMP, GIF, TIFF)"
                else if (made.size == 1) onOpen(made[0])
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected.isEmpty()) {
                    Column(Modifier.weight(1f)) {
                        Text("JINDA", fontSize = 12.sp, color = Gold, letterSpacing = 6.sp)
                        Text("PHOTO STUDIO", fontSize = 26.sp, letterSpacing = 2.sp)
                    }
                    OutlinedButton(onClick = onCollage) { Icon(Icons.Default.Collections, null); Spacer(Modifier.width(6.dp)); Text("Collage maker") }
                    Spacer(Modifier.width(12.dp))
                    Button(onClick = ::openPhotos, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) {
                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Open photos")
                    }
                } else {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Close, "Cancel selection") }
                    Text("${selected.size} selected", Modifier.weight(1f))
                    if (selected.size == 1) TextButton(onClick = { SettingsClipboard.copy(store.loadState(selected.first())); message = "Settings copied" }) {
                        Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text("Copy settings")
                    }
                    TextButton(onClick = {
                        if (SettingsClipboard.copied == null) { message = "Copy settings from a photo first"; return@TextButton }
                        val targets = selected.toList(); selected = emptySet()
                        scope.launch(Dispatchers.Default) {
                            Batch.paste(store, targets) { i, n -> progress = "Applying settings $i/$n" }
                            progress = null
                            withContext(Dispatchers.Main) { refresh() }
                        }
                    }) { Icon(Icons.Default.ContentPaste, null); Spacer(Modifier.width(6.dp)); Text("Paste settings") }
                    TextButton(onClick = {
                        val targets = selected.toList(); selected = emptySet()
                        scope.launch(Dispatchers.Default) {
                            val folder = ProjectStore.picturesDir()
                            val ok = Batch.exportAll(store, targets, ExportOptions(), folder) { i, n -> progress = "Exporting ${minOf(i + 1, n)}/$n" }
                            progress = null
                            message = "Saved $ok photo(s) to ${folder.absolutePath}"
                            Dialogs.openFolder(folder)
                        }
                    }) { Icon(Icons.Default.FileDownload, null, tint = Gold); Spacer(Modifier.width(6.dp)); Text("Export all") }
                    TextButton(onClick = { selected.forEach { store.delete(it) }; selected = emptySet(); refresh() }) {
                        Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Delete")
                    }
                }
            }

            if (ids.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No edits yet", fontSize = 20.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Click “Open photos” to start. JPG, PNG, BMP, GIF and TIFF files are supported.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Text("Your edits · tick the boxes to select several for batch editing", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                LazyVerticalGrid(GridCells.Adaptive(190.dp), contentPadding = PaddingValues(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(ids, key = { it }) { id ->
                        val sel = id in selected
                        Box(
                            Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Panel)
                                .border(if (sel) 3.dp else 0.dp, Gold, RoundedCornerShape(10.dp))
                                .clickable { if (selected.isNotEmpty()) selected = if (sel) selected - id else selected + id else onOpen(id) },
                        ) {
                            Thumb(store, id, version)
                            Checkbox(sel, { selected = if (sel) selected - id else selected + id }, Modifier.align(Alignment.TopStart))
                        }
                    }
                }
            }
        }

        MessageBanner(message, { message = null }, Modifier.align(Alignment.BottomCenter))
        progress?.let {
            Column(Modifier.fillMaxSize().background(Color(0xAA000000)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Gold); Spacer(Modifier.height(12.dp)); Text(it)
            }
        }
    }
}

@Composable
private fun Thumb(store: ProjectStore, id: String, version: Int) {
    val bmp by produceState<ImageBitmap?>(null, id, version) {
        value = withContext(Dispatchers.IO) {
            val t = store.thumb(id)
            Imaging.read(if (t.exists()) t else store.original(id), 480)?.toComposeImageBitmap()
        }
    }
    bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}
