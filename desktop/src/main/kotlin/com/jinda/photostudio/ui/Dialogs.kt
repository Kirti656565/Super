package com.jinda.photostudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.data.ProjectStore
import kotlinx.coroutines.delay
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Shape
import java.awt.geom.PathIterator
import java.io.File
import javax.swing.JFileChooser

/** Native Windows file dialogs. Safe to call from a background thread. */
object Dialogs {
    fun openImages(multiple: Boolean): List<File> {
        val d = FileDialog(null as Frame?, if (multiple) "Open photos" else "Open a photo", FileDialog.LOAD)
        d.isMultipleMode = multiple
        d.setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in Imaging.readable }
        d.isVisible = true
        return d.files.filter { it.extension.lowercase() in Imaging.readable }
    }

    fun saveFile(defaultName: String, dir: File = ProjectStore.picturesDir()): File? {
        val d = FileDialog(null as Frame?, "Save photo", FileDialog.SAVE)
        d.directory = dir.absolutePath
        d.file = defaultName
        d.isVisible = true
        val name = d.file ?: return null
        return File(d.directory, name)
    }

    fun openFolder(dir: File) {
        try { java.awt.Desktop.getDesktop().open(dir) } catch (_: Throwable) {}
    }
}

/** java.awt shape → Compose path (used to preview vector stickers). */
fun Shape.toComposePath(): Path {
    val path = Path()
    val it = getPathIterator(null)
    val c = DoubleArray(6)
    var cx = 0f; var cy = 0f
    while (!it.isDone) {
        when (it.currentSegment(c)) {
            PathIterator.SEG_MOVETO -> { path.moveTo(c[0].toFloat(), c[1].toFloat()); cx = c[0].toFloat(); cy = c[1].toFloat() }
            PathIterator.SEG_LINETO -> { path.lineTo(c[0].toFloat(), c[1].toFloat()); cx = c[0].toFloat(); cy = c[1].toFloat() }
            PathIterator.SEG_QUADTO -> { path.quadraticTo(c[0].toFloat(), c[1].toFloat(), c[2].toFloat(), c[3].toFloat()); cx = c[2].toFloat(); cy = c[3].toFloat() }
            PathIterator.SEG_CUBICTO -> { path.cubicTo(c[0].toFloat(), c[1].toFloat(), c[2].toFloat(), c[3].toFloat(), c[4].toFloat(), c[5].toFloat()); cx = c[4].toFloat(); cy = c[5].toFloat() }
            PathIterator.SEG_CLOSE -> path.close()
        }
        it.next()
    }
    return path
}

/** Small message pill that clears itself after a few seconds. */
@Composable
fun MessageBanner(message: String?, onClear: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(message) { if (message != null) { delay(4000); onClear() } }
    if (message != null) Box(modifier.padding(16.dp).background(Color(0xEE222228), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(message, fontSize = 13.sp)
    }
}
