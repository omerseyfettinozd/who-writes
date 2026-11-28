package io.whowrites.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.whowrites.App
import io.whowrites.app.core.CoreHost
import io.whowrites.app.core.EmbeddedCoreClient
import io.whowrites.app.service.CoreService

class MainActivity : ComponentActivity() {

    private var pendingDeepLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bg = 0xFF0B0F17.toInt() // BgMain
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(bg),
            navigationBarStyle = SystemBarStyle.dark(bg),
        )
        window.decorView.setBackgroundColor(Color.parseColor("#0B0F17"))

        CoreHost.ensureStarted(this)
        CoreService.start(this)
        pendingDeepLink = deepLinkOf(intent)

        setContent {
            val client = remember { EmbeddedCoreClient() }
            val hooks = remember { AndroidPlatformHooks(this) }
            App(
                client = client,
                platform = hooks,
                pendingDeepLink = pendingDeepLink,
                onDeepLinkConsumed = { pendingDeepLink = null },
            )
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
