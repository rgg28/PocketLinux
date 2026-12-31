package app.gamenative.utils.launchdependencies

import android.content.Context
import app.gamenative.R
import app.gamenative.data.GameSource
import app.gamenative.service.SteamService
import app.gamenative.utils.WebView2RuntimeStep
import com.winlator.container.Container
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.io.File

/**
 * Fetches Microsoft's official Evergreen bootstrapper for custom Windows launchers.
 * The bootstrapper is subsequently executed inside the container by WebView2RuntimeStep.
 */
object WebView2RuntimeDependency : LaunchDependency {
    private const val TAG = "WebView2Runtime"
    private const val URL = "https://go.microsoft.com/fwlink/p/?LinkId=2124703"

    override fun appliesTo(container: Container, gameSource: GameSource, gameId: Int): Boolean =
        gameSource == GameSource.CUSTOM_GAME && container.runtime == Container.RUNTIME_WINE

    override fun isSatisfied(context: Context, container: Container, gameSource: GameSource, gameId: Int): Boolean =
        WebView2RuntimeStep.isInstalled(container) ||
            WebView2RuntimeStep.installerFile(container).let { it.isFile && it.length() >= 4096L }

    override fun getLoadingMessage(context: Context, container: Container, gameSource: GameSource, gameId: Int): String =
        context.getString(R.string.downloading)

    override suspend fun install(
        context: Context,
        container: Container,
        callbacks: LaunchDependencyCallbacks,
        gameSource: GameSource,
        gameId: Int,
    ) {
        val destination = WebView2RuntimeStep.installerFile(container)
        val temporary = File(destination.parentFile, destination.name + ".download")
        try {
            destination.parentFile?.mkdirs()
            temporary.delete()
            callbacks.setLoadingProgress(0f)
            SteamService.fetchFile(URL, temporary, callbacks.setLoadingProgress)
            require(temporary.isFile && temporary.length() >= 4096L) {
                "Microsoft WebView2 bootstrapper download is empty or incomplete"
            }
            // PE executables start with the DOS MZ signature.
            temporary.inputStream().use { input ->
                require(input.read() == 'M'.code && input.read() == 'Z'.code) {
                    "Downloaded WebView2 bootstrapper is not a Windows executable"
                }
            }
            if (destination.exists()) destination.delete()
            check(temporary.renameTo(destination)) { "Could not move WebView2 bootstrapper into the Wine prefix" }
            Timber.tag(TAG).i("Microsoft WebView2 bootstrapper downloaded for %s", container.id)
        } catch (e: CancellationException) {
            temporary.delete()
            throw e
        } catch (e: Exception) {
            temporary.delete()
            destination.delete()
            Timber.tag(TAG).e(e, "Could not prepare WebView2 for container %s", container.id)
            throw e
        } finally {
            callbacks.setLoadingProgress(1f)
        }
    }
}
