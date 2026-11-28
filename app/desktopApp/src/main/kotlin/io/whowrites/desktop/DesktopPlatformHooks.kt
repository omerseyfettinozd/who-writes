package io.whowrites.desktop

import io.whowrites.PlatformHooks
import io.whowrites.core.ApiConnectionConfig
import io.whowrites.core.DaemonLauncher
import io.whowrites.util.UiPreferences
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI

/**
 * Process metadata for a running `whowritesd` daemon process.
 */
data class DaemonProcessInfo(
    val pid: Long,
    val command: String? = null,
)

/**
 * Desktop implementation of [PlatformHooks] for Linux and Windows.
 */
class DesktopPlatformHooks(
    private val daemonLauncher: DaemonLauncher = DaemonLauncher(),
    override val appVersion: String = resolveAppVersion(),
    private val osName: String = System.getProperty("os.name").orEmpty(),
    private val desktopBrowserOpener: (URI) -> Boolean = ::openViaAwtDesktop,
    private val desktopFileOpener: (File) -> Boolean = ::openFileViaAwtDesktop,
    private val commandLauncher: (List<String>) -> Boolean = ::launchDetachedCommand,
    private val clipboardWriter: (String) -> Unit = ::writeAwtClipboard,
    private val daemonProcessFinder: () -> DaemonProcessInfo? = ::findRunningDaemonProcess,
    private val uiConfigFileProvider: () -> File = ::defaultUiConfigFile,
    private val onReconnect: () -> Unit = {},
) : PlatformHooks {

    private val prefsLock = Any()

    override val isDesktop: Boolean = true

    override fun openWhatsApp() = openUrl(WHATSAPP_WEB_URL)

    override fun openUrl(url: String) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val file = runCatching { File(uri) }.getOrNull()
            if (file != null && runCatching { desktopFileOpener(file) }.getOrDefault(false)) {
                return
            }
            val target = file?.absolutePath ?: url
            val lowerOs = osName.lowercase()
            when {
                lowerOs.contains("linux") -> runCatching { commandLauncher(listOf("xdg-open", target)) }
                lowerOs.contains("win") -> runCatching { commandLauncher(listOf("explorer.exe", target)) }
            }
            return
        }

        val opened = runCatching { desktopBrowserOpener(uri) }.getOrDefault(false)
        if (opened) return

        val lowerOs = osName.lowercase()
        when {
            lowerOs.contains("linux") -> {
                runCatching { commandLauncher(listOf("xdg-open", url)) }
            }
            lowerOs.contains("win") -> {
                runCatching { commandLauncher(listOf("rundll32", "url.dll,FileProtocolHandler", url)) }
            }
        }
    }

    override fun copyToClipboard(text: String) {
        runCatching { clipboardWriter(text) }
    }

    override fun shareText(fileName: String, mime: String, content: String): String? {
        copyToClipboard(content)
        return null
    }

    override fun getPreference(key: String): String? = synchronized(prefsLock) {
        val raw = readUiConfigText() ?: return null
        UiPreferences.readValue(raw, key)
    }

    override fun setPreference(key: String, value: String?) = synchronized(prefsLock) {
        val next = UiPreferences.writeValue(readUiConfigText(), key, value)
        writeUiConfigText(next)
    }

    override fun reconnectCore() {
        onReconnect()
    }

    private fun readUiConfigText(): String? {
        val file = uiConfigFileProvider()
        if (!file.isFile) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun writeUiConfigText(encoded: String) {
        runCatching {
            val file = uiConfigFileProvider()
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    override fun requestNotificationPermission() = Unit

    override fun isIgnoringBatteryOptimizations(): Boolean? = null

    override fun requestIgnoreBatteryOptimizations() = Unit

    override fun openAutostartSettings() = Unit

    override fun openNotificationChannelSettings() = Unit

    override fun daemonInfo(): String? {
        val apiConfig: ApiConnectionConfig? = runCatching { daemonLauncher.readApiConfig() }.getOrNull()
        val portReachable = apiConfig != null && runCatching {
            daemonLauncher.isPortReachable(apiConfig.port, timeoutMs = 250)
        }.getOrDefault(false)
        val process = runCatching { daemonProcessFinder() }.getOrNull()

        return when {
            process != null && apiConfig != null && portReachable ->
                "çalışıyor (PID ${process.pid}, port ${apiConfig.port})"
            process != null ->
                "çalışıyor (PID ${process.pid})"
            apiConfig != null && portReachable ->
                "çalışıyor (port ${apiConfig.port})"
            apiConfig != null ->
                "çalışmıyor (port ${apiConfig.port})"
            else ->
                "çalışmıyor"
        }
    }

    companion object {
        const val WHATSAPP_WEB_URL = "https://web.whatsapp.com"
        const val DEFAULT_APP_VERSION = "2.1.0"

        fun defaultUiConfigFile(userHome: String = System.getProperty("user.home").orEmpty()): File =
            File(File(File(userHome, ".config"), "who-writes"), "ui.json")

        fun resolveAppVersion(): String {
            System.getProperty("whowrites.version")?.takeIf { it.isNotBlank() }?.let { return it }
            System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() }?.let { return it }
            DesktopPlatformHooks::class.java.`package`?.implementationVersion
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
            return DEFAULT_APP_VERSION
        }

        private fun openViaAwtDesktop(uri: URI): Boolean {
            if (!Desktop.isDesktopSupported()) return false
            val desktop = Desktop.getDesktop()
            if (!desktop.isSupported(Desktop.Action.BROWSE)) return false
            desktop.browse(uri)
            return true
        }

        private fun openFileViaAwtDesktop(file: File): Boolean {
            if (!Desktop.isDesktopSupported()) return false
            val desktop = Desktop.getDesktop()
            if (!desktop.isSupported(Desktop.Action.OPEN)) return false
            desktop.open(file)
            return true
        }

        private fun launchDetachedCommand(command: List<String>): Boolean {
            ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            return true
        }

        private fun writeAwtClipboard(text: String) {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(text), null)
        }

        fun findRunningDaemonProcess(): DaemonProcessInfo? {
            val selfPid = ProcessHandle.current().pid()
            return ProcessHandle.allProcesses()
                .filter { handle -> handle.pid() != selfPid && handle.isAlive }
                .map { handle ->
                    val cmd = handle.info().command().orElse(null)
                    handle.pid() to cmd
                }
                .filter { (_, cmd) -> isDaemonCommand(cmd) }
                .findFirst()
                .map { (pid, cmd) -> DaemonProcessInfo(pid = pid, command = cmd) }
                .orElse(null)
        }

        internal fun isDaemonCommand(command: String?): Boolean {
            if (command.isNullOrBlank()) return false
            val fileName = command
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .lowercase()
            return fileName == "whowritesd" || fileName == "whowritesd.exe"
        }
    }
}
