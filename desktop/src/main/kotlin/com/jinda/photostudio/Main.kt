package com.jinda.photostudio

import androidx.compose.runtime.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.ui.ActiveEditor
import com.jinda.photostudio.ui.CollageScreen
import com.jinda.photostudio.ui.EditorScreen
import com.jinda.photostudio.ui.HomeScreen
import com.jinda.photostudio.ui.JindaTheme

private sealed interface Screen {
    data object Home : Screen
    data object Collage : Screen
    data class Edit(val id: String) : Screen
}

fun main() = application {
    val state = rememberWindowState(size = DpSize(1440.dp, 900.dp))
    val store = remember { ProjectStore() }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }

    Window(
        onCloseRequest = ::exitApplication,
        state = state,
        title = "JINDA PHOTO STUDIO",
        onPreviewKeyEvent = { e ->
            val vm = ActiveEditor.vm
            if (vm == null || e.type != KeyEventType.KeyDown || !e.isCtrlPressed) false
            else when {
                e.key == Key.Z && !e.isShiftPressed -> { vm.undo(); true }
                e.key == Key.Y || (e.key == Key.Z && e.isShiftPressed) -> { vm.redo(); true }
                e.key == Key.C && e.isShiftPressed -> { vm.copySettings(); true }
                e.key == Key.V && e.isShiftPressed -> { vm.pasteSettings(); true }
                e.key == Key.E || e.key == Key.S -> { ActiveEditor.requestExport = true; true }
                else -> false
            }
        },
    ) {
        JindaTheme {
            when (val s = screen) {
                Screen.Home -> HomeScreen(store, onOpen = { screen = Screen.Edit(it) }, onCollage = { screen = Screen.Collage })
                Screen.Collage -> CollageScreen(store, onBack = { screen = Screen.Home }, onOpen = { screen = Screen.Edit(it) })
                is Screen.Edit -> EditorScreen(s.id, store, onBack = { screen = Screen.Home })
            }
        }
    }
}
