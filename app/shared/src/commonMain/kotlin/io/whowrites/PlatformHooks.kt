package io.whowrites

/**
 * Platform-specific hooks implemented separately by Android and Desktop entrypoints.
 */
interface PlatformHooks {
    fun openWhatsApp()

    /** Opens [url] (e.g. `https://wa.me/<phone>`) in the system browser / handler app. */
    fun openUrl(url: String)

    fun copyToClipboard(text: String)
    /** Shares exported text/file; returns null on success or an error description on failure. */
    fun shareText(fileName: String, mime: String, content: String): String?
    fun getPreference(key: String): String? = null
    fun setPreference(key: String, value: String?) {}
    fun reconnectCore() {}
    fun hasNotificationPermission(): Boolean? = null
    fun requestNotificationPermission()
    fun isIgnoringBatteryOptimizations(): Boolean?
    fun requestIgnoreBatteryOptimizations()
    fun openAutostartSettings()
    fun openNotificationChannelSettings()
    fun daemonInfo(): String?
    val appVersion: String
    val isDesktop: Boolean
}
