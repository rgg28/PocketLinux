package app.gamenative.utils.launchdependencies

import android.content.Context
import app.gamenative.data.GameSource
import com.winlator.container.Container
import timber.log.Timber
import java.io.File

/**
 * Diagnoses the Microsoft Edge WebView2 Evergreen Runtime in the exact Wine/Proton
 * prefix selected by a container. Thin Bionic containers expose a writable upper
 * prefix plus a shared base prefix, so both locations must be checked.
 *
 * This remains non-blocking: Microsoft does not officially support WebView2 under
 * Wine/Proton, and finding its files is not proof that its browser process works.
 */
object WebView2RuntimeDiagnosticDependency : LaunchDependency {
    private const val TAG = "WebView2Runtime"

    override fun appliesTo(container: Container, gameSource: GameSource, gameId: Int): Boolean =
        container.runtime == Container.RUNTIME_WINE

    override fun isSatisfied(context: Context, container: Container, gameSource: GameSource, gameId: Int): Boolean {
        val upperPrefix = container.rootDir?.let { File(it, ".wine") }
        val prefixes = linkedSetOf<File>()
        if (upperPrefix?.isDirectory == true) prefixes.add(upperPrefix)
        // Overlay containers keep user changes in .wine and shared runtime files in basePrefix.
        container.basePrefix.takeIf { it.isNotBlank() }?.let(::File)
            ?.takeIf { it.isDirectory }?.let(prefixes::add)

        val runtime = prefixes.asSequence().mapNotNull(::findRuntimeExecutable).firstOrNull()
        val wineVersion = container.wineVersion
        if (runtime != null) {
            Timber.tag(TAG).i(
                "WebView2 files detected for container %s (Wine/Proton %s): %s",
                container.id, wineVersion, runtime.absolutePath,
            )
        } else {
            Timber.tag(TAG).w(
                "WebView2 files not detected for container %s (Wine/Proton %s). Checked prefixes: %s. " +
                    "Launch continues; WebView2 compatibility with Wine/Proton is not guaranteed.",
                container.id, wineVersion, prefixes.joinToString { it.absolutePath },
            )
        }
        // This is diagnostic only; never block unrelated Windows games or launchers.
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
                val direct = File(version, "msedgewebview2.exe")
                if (direct.isFile) return direct
                // Some installers place architecture-specific payloads below the version directory.
                val nested = version.listFiles()?.asSequence()
                    ?.filter { it.isDirectory }
                    ?.map { File(it, "msedgewebview2.exe") }
                    ?.firstOrNull { it.isFile }
                if (nested != null) return nested
            }
        }
        return null
    }
}
