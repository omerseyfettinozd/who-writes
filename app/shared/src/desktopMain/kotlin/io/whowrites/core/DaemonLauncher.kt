package io.whowrites.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

@Serializable
data class ApiConnectionConfig(
    val port: Int,
    val token: String,
)

/**
 * Resolves the desktop core data directory (`api.json`) and launches `whowritesd`
 * when it is not already running.
 */
class DaemonLauncher(
    private val dataDirProvider: () -> File = { defaultDataDir() },
    private val binaryCandidatesProvider: () -> List<File> = { defaultBinaryCandidates() },
    private val json: Json = JsonRpcCodec.DefaultJson,
) {
    companion object {
        const val DEFAULT_START_TIMEOUT_MS = 10_000L
        private const val POLL_INTERVAL_MS = 200L

        fun isWindows(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
            osName.lowercase().contains("win")

        fun defaultDataDir(
            osName: String = System.getProperty("os.name").orEmpty(),
            env: Map<String, String> = System.getenv(),
            userHome: String = System.getProperty("user.home").orEmpty(),
        ): File {
            return if (isWindows(osName)) {
                val appData = env["APPDATA"]?.takeIf { it.isNotBlank() }
                    ?: File(userHome, "AppData/Roaming").path
                File(appData, "WhoWrites")
            } else {
                val xdg = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
                val base = if (xdg != null) File(xdg) else File(userHome, ".local/share")
                File(base, "who-writes")
            }
        }

        fun binaryName(osName: String = System.getProperty("os.name").orEmpty()): String =
            if (isWindows(osName)) "whowritesd.exe" else "whowritesd"

        fun defaultBinaryCandidates(): List<File> {
            val exeName = binaryName()
            val candidates = mutableListOf<File>()

            // Next to packaged Compose Desktop resources/app directory
            System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() }?.let { resDir ->
                val res = File(resDir)
                candidates += File(res, exeName)
                res.parentFile?.let { candidates += File(it, exeName) }
                res.parentFile?.parentFile?.let { candidates += File(it, exeName) }
            }

            // Next to the running JAR / classes directory
            runCatching {
                val location = DaemonLauncher::class.java.protectionDomain?.codeSource?.location?.toURI()
                if (location != null) {
                    val codeFile = File(location)
                    val dir = if (codeFile.isDirectory) codeFile else codeFile.parentFile
                    if (dir != null) {
                        candidates += File(dir, exeName)
                        dir.parentFile?.let { candidates += File(it, exeName) }
                    }
                }
            }

            // Current working directory
            candidates += File(System.getProperty("user.dir").orEmpty(), exeName)

            return candidates.distinctBy { it.absolutePath }
        }
    }

    fun apiConfigFile(): File = File(dataDirProvider(), "api.json")

    fun readApiConfig(): ApiConnectionConfig? {
        val file = apiConfigFile()
        if (!file.isFile) return null
        return runCatching {
            val content = file.readText(Charsets.UTF_8)
            val cfg = json.decodeFromString(ApiConnectionConfig.serializer(), content)
            cfg.takeIf { it.port in 1..65535 && it.token.isNotBlank() }
        }.getOrNull()
    }

    fun isPortReachable(port: Int, timeoutMs: Int = 400): Boolean {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Resolves an active [ApiConnectionConfig]. If `api.json` is missing or the daemon is
     * not listening, starts `whowritesd` and waits up to [timeoutMs] (default 10s).
     * Throws [IllegalStateException] with a clear diagnostic message if startup fails.
     */
    suspend fun ensureDaemonRunning(timeoutMs: Long = DEFAULT_START_TIMEOUT_MS): ApiConnectionConfig =
        withContext(Dispatchers.IO) {
            readApiConfig()?.let { existing ->
                if (isPortReachable(existing.port)) {
                    return@withContext existing
                }
            }

            val executable = resolveExecutable()
                ?: throw IllegalStateException(
                    "Core daemon binary '${binaryName()}' was not found next to the app or on PATH.",
                )

            val process = try {
                ProcessBuilder(executable)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            } catch (e: Exception) {
                throw IllegalStateException("Failed to start core daemon '$executable': ${e.message}", e)
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val cfg = readApiConfig()
                if (cfg != null && isPortReachable(cfg.port)) {
                    return@withContext cfg
                }
                if (!process.isAlive) {
                    val exitCode = process.exitValue()
                    throw IllegalStateException("Core daemon exited prematurely with code $exitCode.")
                }
                delay(POLL_INTERVAL_MS)
            }

            throw IllegalStateException(
                "Timed out after ${timeoutMs}ms waiting for core daemon to listen.",
            )
        }

    private fun resolveExecutable(): String? {
        for (candidate in binaryCandidatesProvider()) {
            if (candidate.isFile && candidate.canExecute()) {
                return candidate.absolutePath
            }
        }
        val exeName = binaryName()
        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            val file = File(dir, exeName)
            if (file.isFile && file.canExecute()) {
                return file.absolutePath
            }
        }
        return null
    }
}
