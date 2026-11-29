package io.whowrites.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import io.whowrites.App
import io.whowrites.ui.theme.WhoWritesTheme
import io.whowrites.app.service.Watchdog
import io.whowrites.app.core.CoreHost
import io.whowrites.app.service.CoreService

class MainActivity : ComponentActivity() {

    private var pendingDeepLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sutBackground = 0xFFF7F1E8.toInt() // SutBackground
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(sutBackground, sutBackground),
            navigationBarStyle = SystemBarStyle.light(sutBackground, sutBackground),
        )
        window.decorView.setBackgroundColor(sutBackground)

        CoreHost.ensureStarted(this)
        CoreService.start(this)
        Watchdog.schedule(this)
        Watchdog.runOnce(this)
        if (savedInstanceState == null) {
            pendingDeepLink = deepLinkOf(intent)
        }

        setContent {
            val hooks = remember(this) { AndroidPlatformHooks(this) }
            Box {
                App(
                    client = CoreHost.uiClient,
                    platform = hooks,
                    pendingDeepLink = pendingDeepLink,
                    onDeepLinkConsumed = { pendingDeepLink = null },
                )
                WhoWritesTheme { BackgroundGate(hooks) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkOf(intent)?.let { pendingDeepLink = it }
    }

    private fun deepLinkOf(intent: Intent?): String? =
        intent?.data?.takeIf { it.scheme == "whowrites" }?.toString()
}
