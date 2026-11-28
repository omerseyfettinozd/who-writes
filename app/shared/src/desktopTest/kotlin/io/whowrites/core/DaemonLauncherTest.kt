package io.whowrites.core

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DaemonLauncherTest {

    @Test
    fun resolvesLinuxAndWindowsDataDirs() {
        val xdgDir = DaemonLauncher.defaultDataDir(
            osName = "Linux",
            env = mapOf("XDG_DATA_HOME" to "/custom/data"),
            userHome = "/home/tester",
        )
        assertEquals(File("/custom/data/who-writes"), xdgDir)

        val fallbackLinuxDir = DaemonLauncher.defaultDataDir(
            osName = "Linux",
            env = emptyMap(),
            userHome = "/home/tester",
        )
        assertEquals(File("/home/tester/.local/share/who-writes"), fallbackLinuxDir)

        val windowsDir = DaemonLauncher.defaultDataDir(
            osName = "Windows 11",
            env = mapOf("APPDATA" to "C:/Users/tester/AppData/Roaming"),
            userHome = "C:/Users/tester",
        )
        assertEquals(File("C:/Users/tester/AppData/Roaming", "WhoWrites"), windowsDir)
    }

    @Test
    fun readsValidAndRejectsInvalidApiJson() {
        val tempDir = createTempDirectory("whowrites-launcher-test").toFile()
        try {
            val launcher = DaemonLauncher(dataDirProvider = { tempDir })
            assertNull(launcher.readApiConfig())

            val apiFile = File(tempDir, "api.json")
            apiFile.writeText("""{"port":47321,"token":"abcdef123456"}""")
            assertEquals(ApiConnectionConfig(port = 47321, token = "abcdef123456"), launcher.readApiConfig())

            apiFile.writeText("""{"port":0,"token":"abcdef"}""")
            assertNull(launcher.readApiConfig())

            apiFile.writeText("""{"port":47321,"token":""}""")
            assertNull(launcher.readApiConfig())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
