package io.whowrites.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.whowrites.App
import java.awt.Dimension

fun main() = application {
    val windowState = rememberWindowState(width = 1180.dp, height = 760.dp)
    Window(
        onCloseRequest = ::exitApplication,
        title = "Who Writes",
        state = windowState,
    ) {
        LaunchedEffect(window) {
            window.minimumSize = Dimension(900, 600)
        }
        App()
    }
}
