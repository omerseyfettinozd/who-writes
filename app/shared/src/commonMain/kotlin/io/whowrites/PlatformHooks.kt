package io.whowrites

/**
 * Platform-specific hooks implemented separately by Android and Desktop entrypoints.
 */
interface PlatformHooks {
    fun openWhatsApp()
    fun copyToClipboard(text: String)
    fun requestNotificationPermission()
    fun isIgnoringBatteryOptimizations(): Boolean?
    fun requestIgnoreBatteryOptimizations()
    fun openAutostartSettings()
    fun openNotificationChannelSettings()
    fun daemonInfo(): String?
    val appVersion: String
    val isDesktop: Boolean
}
