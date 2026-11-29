package io.whowrites.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.whowrites.PlatformHooks
import io.whowrites.app.core.CoreHost
import io.whowrites.core.CoreApi
import io.whowrites.model.ConnState
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryCream
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.rememberFrauncesFontFamily
import io.whowrites.ui.theme.rememberNunitoFontFamily
import kotlinx.coroutines.delay

private const val PREF_BATTERY_GATE_DONE = "android_battery_gate_done"
private const val PREF_AUTOSTART_GATE_DONE = "android_autostart_gate_done"

private fun isOemWithAutostart(): Boolean {
    val m = Build.MANUFACTURER.lowercase()
    return m.contains("honor") || m.contains("huawei")
}

private enum class Gate { None, Battery, Autostart }

/**
 * One-time full-screen steps shown after pairing: the battery-optimization exemption
 * (and, on Honor/Huawei, the auto-start screen). Later reminders live in Settings -> health card.
 */
@Composable
fun BackgroundGate(platform: PlatformHooks) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(AndroidPlatformHooks.PREFS_NAME, Context.MODE_PRIVATE) }
    var paired by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var gate by remember { mutableStateOf(Gate.None) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) {
        val api = CoreApi(CoreHost.uiClient)
        while (!paired) {
            val conn = runCatching { api.statusGet().conn }.getOrNull()
            if (conn != null && conn != ConnState.UNPAIRED && conn != ConnState.PAIRING &&
                conn != ConnState.LOGGED_OUT
            ) {
                paired = true
            } else {
                delay(2_000)
            }
        }
    }

    LaunchedEffect(paired, resumeTick) {
        if (!paired || gate != Gate.None) return@LaunchedEffect
        val pm = context.getSystemService(PowerManager::class.java)
        val exempt = pm?.isIgnoringBatteryOptimizations(context.packageName) != false
        if (!exempt && prefs.getString(PREF_BATTERY_GATE_DONE, null) == null) {
            gate = Gate.Battery
        } else if (isOemWithAutostart() && prefs.getString(PREF_AUTOSTART_GATE_DONE, null) == null) {
            gate = Gate.Autostart
        }
    }

    if (gate == Gate.None) return

    fun finish(next: Gate) {
        if (gate == Gate.Battery) prefs.edit().putString(PREF_BATTERY_GATE_DONE, "1").apply()
        if (gate == Gate.Autostart) prefs.edit().putString(PREF_AUTOSTART_GATE_DONE, "1").apply()
        gate = if (next == Gate.Autostart && isOemWithAutostart() &&
            prefs.getString(PREF_AUTOSTART_GATE_DONE, null) == null
        ) {
            Gate.Autostart
        } else {
            Gate.None
        }
    }

    BackHandler { finish(Gate.None) }

    val fraunces = rememberFrauncesFontFamily()
    val nunito = rememberNunitoFontFamily()
    val battery = gate == Gate.Battery
    Box(
        Modifier
            .fillMaxSize()
            .background(SutBackground)
            .clickable(enabled = false) {}
            .systemBarsPadding()
            .padding(horizontal = 28.dp),
    ) {
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                stringResource(if (battery) R.string.battery_gate_title else R.string.autostart_gate_title),
                fontFamily = fraunces,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                color = EspressoText,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(if (battery) R.string.battery_gate_body else R.string.autostart_gate_body),
                fontFamily = nunito,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = MutedText,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(KahvePrimary)
                    .clickable {
                        if (battery) {
                            platform.requestIgnoreBatteryOptimizations()
                            finish(Gate.Autostart)
                        } else {
                            platform.openAutostartSettings()
                            finish(Gate.None)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(if (battery) R.string.battery_gate_button else R.string.autostart_gate_button),
                    fontFamily = nunito,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = OnPrimaryCream,
                )
            }
            if (!battery) {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.autostart_gate_skip),
                    fontFamily = nunito,
                    fontWeight = FontWeight.SemiBold,
                    color = MutedText,
                    modifier = Modifier.clickable { finish(Gate.None) }.padding(12.dp),
                )
            }
        }
    }
}
