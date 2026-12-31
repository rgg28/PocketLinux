package app.gamenative.utils.launchdependencies

import android.content.Context
import app.gamenative.data.GameSource
import com.winlator.container.Container
import timber.log.Timber
import java.io.File

/**
 * Diagnoses the Microsoft Edge WebView2 Evergreen Runtime inside a Wine prefix.
 *
 * This deliberately does not download or execute Microsoft's Windows installer:
 * WebView2 is not officially supported under Wine/Proton, so a successful installer
 * exit would not prove that the runtime can initialize. The diagnostic is non-blocking.
 */
object WebView2RuntimeDiagnosticDependency : LaunchDependency {
    private const val TAG = "WebView2Runtime"

    override fun appliesTo(container: Container, gameSource: GameSource, gameId: Int): Boolean =
        container.runtime == Container.RUNTIME_WINE

    override fun isSatisfied(context: Context, container: Container, gameSource: GameSource, gameId: Int): Boolean {
        val prefix = container.rootDir?.let { File(it, ".wine") }
        val runtime = prefix?.let(::findRuntimeExecutable)
        if (runtime != null) {
            Timber.tag(TAG).i("WebView2 runtime files detected: %s", runtime.absolutePath)
        } else {
            Timber.tag(TAG).w(
                "WebView2 runtime not detected in Wine prefix for container %s; launch will continue. " +
                    "WebView2 compatibility with Wine/Proton is not guaranteed.",
                container.id,
            )
        }
        // Diagnostics must never block unrelated Windows games or custom launchers.
        return true
    }

    override fun getLoadingMessage(context: Context, container: Container, gameSource: GameSource, gameId: Int): String = ""

    override suspend fun install(
        context: Context,
        container: Container,
        callbacks: LaunchDependencyCallbacks,
        gameSource: GameSource,
        gameId: Int,
    ) = Unit

    internal fun findRuntimeExecutable(prefix: File): File? {
        val driveC = File(prefix, "drive_c")
        val installRoots = listOf(
            File(driveC, "Program Files (x86)/Microsoft/EdgeWebView/Application"),
            File(driveC, "Program Files/Microsoft/EdgeWebView/Application"),
        )
        for (root in installRoots) {
            if (!root.isDirectory) continue
            val versions = root.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
            for (version in versions) {
                val executable = File(version, "msedgewebview2.exe")
                if (executable.isFile) return executable
            }
        }
        return null
    }
}
