package com.jinda.photostudio.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.editor.SettingsClipboard
import com.jinda.photostudio.render.Batch
import com.jinda.photostudio.render.ExportOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(onOpen: (String) -> Unit, onCollage: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { ProjectStore(ctx) }
    val scope = rememberCoroutineScope()
    var ids by remember { mutableStateOf(store.list()) }
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var progress by remember { mutableStateOf<String?>(null) }
    var addMenu by remember { mutableStateOf(false) }

    fun refresh() { ids = store.list(); version++ }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        progress = "Importing…"
        scope.launch {
            val made = withContext(Dispatchers.IO) { uris.mapNotNull { store.importUri(it) } }
            progress = null
            refresh()
            if (made.isEmpty()) Toast.makeText(ctx, "Couldn't open that photo", Toast.LENGTH_SHORT).show()
            else if (made.size == 1) onOpen(made[0])
        }
    }

    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { importUris(it) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) importUris(listOf(it)) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { importUris(listOf(it)) } }

    Box(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            // header
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected.isEmpty()) {
                    Column(Modifier.weight(1f)) {
                        Text("JINDA", fontSize = 12.sp, color = Gold, letterSpacing = 6.sp)
                        Text("PHOTO STUDIO", fontSize = 22.sp, letterSpacing = 2.sp)
                    }
                    IconButton(onClick = onCollage) { Icon(Icons.Default.Collections, "Collage maker", tint = Gold) }
                } else {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Close, "Cancel selection") }
                    Text("${selected.size} selected", Modifier.weight(1f))
                    if (selected.size == 1) IconButton(onClick = {
                        SettingsClipboard.copy(store.loadState(selected.first())); Toast.makeText(ctx, "Settings copied", Toast.LENGTH_SHORT).show()
                    }) { Icon(Icons.Default.ContentCopy, "Copy settings") }
                    IconButton(onClick = {
                        if (SettingsClipboard.copied == null) { Toast.makeText(ctx, "Copy settings from a photo first", Toast.LENGTH_SHORT).show(); return@IconButton }
                        val targets = selected.toList(); selected = emptySet()
                        scope.launch {
                            withContext(Dispatchers.Default) { Batch.paste(ctx, store, targets) { i, n -> progress = "Applying settings $i/$n" } }
                            progress = null; refresh()
                        }
                    }) { Icon(Icons.Default.ContentPaste, "Paste settings to all") }
                    IconButton(onClick = {
                        val targets = selected.toList(); selected = emptySet()
                        scope.launch {
                            val ok = withContext(Dispatchers.Default) { Batch.exportAll(ctx, store, targets, ExportOptions()) { i, n -> progress = "Exporting ${i + 1}/$n" } }
                            progress = null
                            Toast.makeText(ctx, "Saved $ok photo(s) to Pictures/JINDA Photo Studio", Toast.LENGTH_LONG).show()
                        }
                    }) { Icon(Icons.Default.FileDownload, "Export all", tint = Gold) }
                    IconButton(onClick = { selected.forEach { store.delete(it) }; selected = emptySet(); refresh() }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }

            if (ids.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No edits yet", fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Tap + to open a photo, take one with the camera, or import a RAW (DNG) file.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Text("Your edits · long-press to select several for batch editing", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                LazyVerticalGrid(GridCells.Adaptive(110.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ids, key = { it }) { id ->
                        val sel = id in selected
                        Box(
                            Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Panel)
                                .border(if (sel) 3.dp else 0.dp, Gold, RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = { if (selected.isNotEmpty()) selected = if (sel) selected - id else selected + id else onOpen(id) },
                                    onLongClick = { selected = if (sel) selected - id else selected + id },
                                ),
                        ) { Thumb(store, id, version) }
                    }
                }
            }
        }

        if (selected.isEmpty()) {
            Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
                FloatingActionButton(onClick = { addMenu = true }, containerColor = Gold, contentColor = Ink) { Icon(Icons.Default.Add, "Add photo") }
                DropdownMenu(addMenu, { addMenu = false }) {
                    DropdownMenuItem(text = { Text("Photos (pick several for batch)") }, leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) },
                        onClick = { addMenu = false; pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    DropdownMenuItem(text = { Text("Files (RAW / DNG)") }, leadingIcon = { Icon(Icons.Default.Folder, null) },
                        onClick = { addMenu = false; pickFile.launch(arrayOf("image/*")) })
                    DropdownMenuItem(text = { Text("Camera") }, leadingIcon = { Icon(Icons.Default.PhotoCamera, null) }, onClick = {
                        addMenu = false
                        val f = File(File(ctx.cacheDir, "camera").apply { mkdirs() }, "shot_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                        cameraUri = uri; camera.launch(uri)
                    })
                }
            }
        }

        progress?.let {
            Column(Modifier.fillMaxSize().background(Color(0xAA000000)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Gold); Spacer(Modifier.height(12.dp)); Text(it)
            }
        }
    }
}

@Composable
private fun Thumb(store: ProjectStore, id: String, version: Int) {
    val bmp by produceState<Bitmap?>(null, id, version) {
        value = withContext(Dispatchers.IO) {
            val t = store.thumb(id)
            if (t.exists()) ProjectStore.decode(t, 480) else ProjectStore.decode(store.original(id), 480)
        }
    }
    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}
