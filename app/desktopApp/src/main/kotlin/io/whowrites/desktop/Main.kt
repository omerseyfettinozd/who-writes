package io.whowrites.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.whowrites.App
import io.whowrites.core.DaemonLauncher
import io.whowrites.core.WebSocketCoreClient
import org.jetbrains.skia.Image
import java.awt.Color as AwtColor
import java.awt.Dimension
import kotlin.system.exitProcess

private const val APP_TITLE = "Who Writes"
private const val WINDOW_WIDTH_DP = 1180
private const val WINDOW_HEIGHT_DP = 760
private const val MIN_WINDOW_WIDTH_PX = 900
private const val MIN_WINDOW_HEIGHT_PX = 600
private const val ICON_RESOURCE = "who-writes.png"

fun main(args: Array<String>) {
    // `--minimized` is accepted without error and ignored here because the UI
    // runs separately from the background daemon (`whowritesd`).
    val initialDeepLink = extractInitialDeepLink(args)

    application {
        val daemonLauncher = remember { DaemonLauncher() }
        val coreClient = remember(daemonLauncher) {
            WebSocketCoreClient(daemonLauncher = daemonLauncher)
        }
        val platformHooks = remember(daemonLauncher, coreClient) {
            DesktopPlatformHooks(
                daemonLauncher = daemonLauncher,
                onReconnect = coreClient::reconnect,
            )
        }
        val windowIcon = remember { loadWindowIcon() }
        val windowState = rememberWindowState(
            width = WINDOW_WIDTH_DP.dp,
            height = WINDOW_HEIGHT_DP.dp,
        )

        Window(
            onCloseRequest = {
                // Closing the window terminates only the UI client; the daemon keeps running.
                coreClient.close()
                exitApplication()
            },
            title = APP_TITLE,
            icon = windowIcon,
            state = windowState,
        ) {
            LaunchedEffect(window) {
                window.minimumSize = Dimension(MIN_WINDOW_WIDTH_PX, MIN_WINDOW_HEIGHT_PX)
                window.background = AwtColor(0xF7, 0xF1, 0xE8)
            }
            App(
                client = coreClient,
                platform = platformHooks,
                initialRoute = initialDeepLink,
            )
        }
    }
    // application {} returns once the window is closed, but ktor's CIO engine
    // keeps non-daemon threads alive; end the UI process explicitly.
    exitProcess(0)
}

internal fun extractInitialDeepLink(args: Array<String>): String? =
    args.firstOrNull { it.startsWith("whowrites://", ignoreCase = true) }

private fun loadWindowIcon(): Painter? = runCatching {
    val bytes = Thread.currentThread().contextClassLoader
        ?.getResourceAsStream(ICON_RESOURCE)
        ?.use { it.readBytes() }
        ?: return null
    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}.getOrNull()
