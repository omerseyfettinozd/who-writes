package io.whowrites.desktop

import io.whowrites.core.DaemonLauncher
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPlatformHooksTest {

    @Test
    fun openWhatsAppUsesDesktopBrowseFirst() {
        var openedUri: URI? = null
        val fallbackCalls = mutableListOf<List<String>>()
        val hooks = DesktopPlatformHooks(
            osName = "Linux",
            desktopBrowserOpener = { uri ->
                openedUri = uri
                true
            },
            commandLauncher = { cmd ->
                fallbackCalls += cmd
                true
            },
            clipboardWriter = {},
            daemonProcessFinder = { null },
        )

        hooks.openWhatsApp()

        assertEquals(URI(DesktopPlatformHooks.WHATSAPP_WEB_URL), openedUri)
        assertTrue(fallbackCalls.isEmpty())
    }

    @Test
    fun openWhatsAppFallsBackToXdgOpenOnLinux() {
        val fallbackCalls = mutableListOf<List<String>>()
        val hooks = DesktopPlatformHooks(
            osName = "Linux",
            desktopBrowserOpener = { false },
            commandLauncher = { cmd ->
                fallbackCalls += cmd
                true
            },
            clipboardWriter = {},
            daemonProcessFinder = { null },
        )

        hooks.openWhatsApp()

        assertEquals(listOf(listOf("xdg-open", DesktopPlatformHooks.WHATSAPP_WEB_URL)), fallbackCalls)
    }

    @Test
    fun copyToClipboardDelegatesToWriterAndNoOpsBehaveCorrectly() {
        var copied: String? = null
        val hooks = DesktopPlatformHooks(
            clipboardWriter = { copied = it },
            daemonProcessFinder = { null },
        )

        hooks.copyToClipboard("ABCD-EFGH")
        assertEquals("ABCD-EFGH", copied)
        assertTrue(hooks.isDesktop)
        assertNull(hooks.isIgnoringBatteryOptimizations())
        hooks.requestNotificationPermission()
        hooks.requestIgnoreBatteryOptimizations()
        hooks.openAutostartSettings()
        hooks.openNotificationChannelSettings()
    }

    @Test
    fun daemonInfoReportsRunningWithPidAndPort() {
        val tempDir = createTempDirectory("whowrites-hooks-test").toFile()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            try {
                File(tempDir, "api.json").writeText(
                    """{"port":${server.localPort},"token":"test-token"}""",
                )
                val launcher = DaemonLauncher(dataDirProvider = { tempDir })
                val hooks = DesktopPlatformHooks(
                    daemonLauncher = launcher,
                    clipboardWriter = {},
                    daemonProcessFinder = { DaemonProcessInfo(pid = 4321L, command = "/usr/bin/whowritesd") },
                )

                assertEquals(
                    "çalışıyor (PID 4321, port ${server.localPort})",
                    hooks.daemonInfo(),
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun daemonInfoReportsStoppedWhenApiMissingAndNoProcess() {
        val tempDir = createTempDirectory("whowrites-hooks-empty").toFile()
        try {
            val launcher = DaemonLauncher(dataDirProvider = { tempDir })
            val hooks = DesktopPlatformHooks(
                daemonLauncher = launcher,
                clipboardWriter = {},
                daemonProcessFinder = { null },
            )

            assertEquals("çalışmıyor", hooks.daemonInfo())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun isDaemonCommandMatchesLinuxAndWindowsNamesOnly() {
        assertTrue(DesktopPlatformHooks.isDaemonCommand("/opt/WhoWrites/lib/app/resources/whowritesd"))
        assertTrue(DesktopPlatformHooks.isDaemonCommand("C:\\Program Files\\WhoWrites\\app\\resources\\whowritesd.exe"))
        assertTrue(DesktopPlatformHooks.isDaemonCommand("whowritesd"))
        assertTrue(DesktopPlatformHooks.isDaemonCommand("whowritesd.exe"))
        assertFalse(DesktopPlatformHooks.isDaemonCommand("/usr/bin/WhoWrites"))
        assertFalse(DesktopPlatformHooks.isDaemonCommand(null))
    }

    @Test
    fun extractInitialDeepLinkIgnoresMinimizedFlagAndFindsUri() {
        assertNull(extractInitialDeepLink(arrayOf("--minimized")))
        assertEquals(
            "whowrites://contact/905551112233@s.whatsapp.net",
            extractInitialDeepLink(arrayOf("--minimized", "whowrites://contact/905551112233@s.whatsapp.net")),
        )
    }

    @Test
    fun openUrlWithFileSchemeOpensFolderViaDesktopOpenOrFallback() {
        var openedFile: File? = null
        val fallbackCalls = mutableListOf<List<String>>()
        val hooks = DesktopPlatformHooks(
            osName = "Linux",
            desktopBrowserOpener = { false },
            desktopFileOpener = { file ->
                openedFile = file
                true
            },
            commandLauncher = { cmd ->
                fallbackCalls += cmd
                true
            },
            clipboardWriter = {},
            daemonProcessFinder = { null },
        )

        hooks.openUrl("file:///tmp/who%20writes/exports")
        assertEquals(File("/tmp/who writes/exports"), openedFile)
        assertTrue(fallbackCalls.isEmpty())

        val fallbackHooks = DesktopPlatformHooks(
            osName = "Linux",
            desktopBrowserOpener = { false },
            desktopFileOpener = { false },
            commandLauncher = { cmd ->
                fallbackCalls += cmd
                true
            },
            clipboardWriter = {},
            daemonProcessFinder = { null },
        )
        fallbackHooks.openUrl("file:///tmp/who%20writes/exports")
        assertEquals(listOf(listOf("xdg-open", "/tmp/who writes/exports")), fallbackCalls)
    }

    @Test
    fun preferencesPersistInUiJsonAcrossInstances() {
        val dir = createTempDirectory("who-writes-ui-test").toFile()
        try {
            val configFile = File(dir, "ui.json")
            val hooks1 = DesktopPlatformHooks(
                osName = "Linux",
                desktopBrowserOpener = { false },
                desktopFileOpener = { false },
                commandLauncher = { false },
                clipboardWriter = {},
                daemonProcessFinder = { null },
                uiConfigFileProvider = { configFile },
            )
            assertNull(hooks1.getPreference("mutedPrevious"))
            hooks1.setPreference("mutedPrevious", """{"|905551112233@s.whatsapp.net":null}""")
            assertEquals("""{"|905551112233@s.whatsapp.net":null}""", hooks1.getPreference("mutedPrevious"))

            val hooks2 = DesktopPlatformHooks(
                osName = "Linux",
                desktopBrowserOpener = { false },
                desktopFileOpener = { false },
                commandLauncher = { false },
                clipboardWriter = {},
                daemonProcessFinder = { null },
                uiConfigFileProvider = { configFile },
            )
            assertEquals("""{"|905551112233@s.whatsapp.net":null}""", hooks2.getPreference("mutedPrevious"))

            hooks2.setPreference("mutedPrevious", null)
            assertNull(hooks2.getPreference("mutedPrevious"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
