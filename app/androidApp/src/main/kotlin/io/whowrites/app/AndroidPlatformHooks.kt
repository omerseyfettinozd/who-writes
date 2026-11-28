package io.whowrites.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.whowrites.PlatformHooks
import io.whowrites.app.core.CoreHost
import io.whowrites.app.notify.WhatsAppLauncher
import java.io.File

/** Android implementation of [PlatformHooks] (DESIGN §3.4 "Arka plan", §3.5). */
class AndroidPlatformHooks(private val activity: Activity) : PlatformHooks {

    override val appVersion: String = BuildConfig.VERSION_NAME
    override val isDesktop: Boolean = false
    private val prefs by lazy {
        activity.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun openWhatsApp() {
        val intent = WhatsAppLauncher.launchIntent(activity)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.whatsapp"))
        start(intent)
    }

    override fun openUrl(url: String) {
        start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    override fun copyToClipboard(text: String) {
        val cm = activity.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("Who Writes", text))
    }

    override fun shareText(fileName: String, mime: String, content: String): String? {
        val safeName = fileName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "export.txt" }
        return try {
            val exportsDir = File(activity.cacheDir, EXPORTS_DIR)
            if (!exportsDir.exists() && !exportsDir.mkdirs()) {
                return "Could not create export directory"
            }
            val outFile = File(exportsDir, safeName)
            outFile.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(activity, EXPORT_AUTHORITY, outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, safeName)
                clipData = ClipData.newUri(activity.contentResolver, safeName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, safeName).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(chooser)
            null
        } catch (e: Exception) {
            e.localizedMessage ?: e.javaClass.simpleName
        }
    }

    override fun getPreference(key: String): String? = prefs.getString(key, null)

    override fun setPreference(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    override fun reconnectCore() {
        CoreHost.networkChanged()
    }

    override fun hasNotificationPermission(): Boolean? {
        if (!NotificationManagerCompat.from(activity).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return true
    }

    override fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATIONS,
            )
        } else {
            openNotificationChannelSettings()
        }
    }

    override fun isIgnoringBatteryOptimizations(): Boolean? {
        val pm = activity.getSystemService(PowerManager::class.java) ?: return null
        return pm.isIgnoringBatteryOptimizations(activity.packageName)
    }

    @SuppressLint("BatteryLife") // Core purpose: keep a live socket for presence events.
    override fun requestIgnoreBatteryOptimizations() {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${activity.packageName}"))
        if (!start(direct)) start(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    override fun openAutostartSettings() {
        for (component in OEM_AUTOSTART) {
            if (start(Intent().setComponent(component))) return
        }
        start(appDetails())
    }

    override fun openNotificationChannelSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        } else {
            appDetails()
        }
        if (!start(intent)) start(appDetails())
    }

    override fun daemonInfo(): String? = null

    private fun appDetails() =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))

    private fun start(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    companion object {
        const val REQUEST_NOTIFICATIONS = 4201
        const val PREFS_NAME = "who_writes_ui"
        const val EXPORT_AUTHORITY = "io.whowrites.app.exports"
        private const val EXPORTS_DIR = "exports"

        /** Known vendor "autostart / app launch" screens; first resolvable one wins. */
        private val OEM_AUTOSTART = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        )
    }
}
