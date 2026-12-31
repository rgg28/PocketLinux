package app.gamenative.utils

import app.gamenative.data.GameSource
import app.gamenative.enums.Marker
import com.winlator.container.Container
import com.winlator.xenvironment.ImageFs
import java.io.File
import timber.log.Timber

/**
 * Installs Microsoft's Evergreen WebView2 bootstrapper inside the selected container's
 * Wine prefix. The installer is launched by the normal Proton/Wine pre-install session,
 * never by the Android host and never against another container.
 */
object WebView2RuntimeStep : PreInstallStep {
    private const val TAG = "WebView2Runtime"
    const val INSTALLER_NAME = "MicrosoftEdgeWebview2Setup.exe"
    private const val WINDOWS_INSTALLER =
        "C:\\users\\${ImageFs.USER}\\AppData\\Local\\Temp\\$INSTALLER_NAME"

    override val marker: Marker = Marker.WEBVIEW2_RUNTIME_INSTALLED
    override val viaShell: Boolean = false
    override val keepsBootSplash: Boolean = true

    override fun appliesTo(container: Container, gameSource: GameSource, gameDirPath: String): Boolean =
        gameSource == GameSource.CUSTOM_GAME && container.runtime == Container.RUNTIME_WINE

    override fun buildCommand(
        container: Container,
        appId: String,
        gameSource: GameSource,
        gameDir: File,
        gameDirPath: String,
    ): String? {
        if (isInstalled(container)) return null
        val installer = installerFile(container)
        if (!installer.isFile || installer.length() < 4096L) {
            Timber.tag(TAG).w("WebView2 bootstrapper is missing for %s; launch dependency will fetch it", container.id)
            return null
        }
        return "\"$WINDOWS_INSTALLER\" /silent /install"
    }

    override fun afterRun(container: Container) {
        val installed = isInstalled(container)
        installerFile(container).delete()
        if (installed) {
            Timber.tag(TAG).i("WebView2 Evergreen Runtime installed in container %s (Wine/Proton %s)",
                container.id, container.wineVersion)
        } else {
            Timber.tag(TAG).e("WebView2 installer exited but runtime was not found in container %s (Wine/Proton %s)",
                container.id, container.wineVersion)
        }
    }

    fun installerFile(container: Container): File {
        val prefix = File(container.rootDir, ".wine")
        return File(prefix, "drive_c/users/${ImageFs.USER}/AppData/Local/Temp/$INSTALLER_NAME")
    }

    fun isInstalled(container: Container): Boolean {
        val prefixes = linkedSetOf<File>()
        val upper = File(container.rootDir, ".wine")
        if (upper.isDirectory) prefixes.add(upper)
        container.basePrefix.takeIf { it.isNotBlank() }?.let(::File)
            ?.takeIf { it.isDirectory }?.let(prefixes::add)
        return prefixes.any { prefix ->
            val driveC = File(prefix, "drive_c")
            listOf(
                File(driveC, "Program Files (x86)/Microsoft/EdgeWebView/Application"),
                File(driveC, "Program Files/Microsoft/EdgeWebView/Application"),
            ).any { root ->
                root.listFiles()?.any { version ->
                    version.isDirectory && (
                        File(version, "msedgewebview2.exe").isFile ||
                        version.listFiles()?.any { File(it, "msedgewebview2.exe").isFile } == true
                    )
                } == true
            }
        }
    }
}
