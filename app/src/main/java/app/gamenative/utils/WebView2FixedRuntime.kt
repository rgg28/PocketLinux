package app.gamenative.utils

import android.content.Context
import com.winlator.container.Container
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/**
 * Manually manages the x64 Microsoft WebView2 Fixed Version runtime in one Wine container.
 * The CAB is unpacked on Android; no Wine/Proton installer or registry modification is used.
 */
object WebView2FixedRuntime {
    const val VERSION = "159.0.4402.78"
    const val DOWNLOAD_URL = "https://github.com/libnyanpasu/webview2-runtime-archive/releases/download/159.0.4402.78/Microsoft.WebView2.FixedVersionRuntime.x64.cab"
    private const val RUNTIME_DIR = "WebView2Fixed"
    private const val ENV_NAME = "WEBVIEW2_BROWSER_EXECUTABLE_FOLDER"
    private const val BLOCK_BYTES = 1024 * 1024
    private const val MAX_ENTRIES = 50_000
    private const val MAX_EXPANDED_BYTES = 1536L * 1024 * 1024

    data class Status(val installed: Boolean, val executableFolder: String? = null)

    fun status(context: Context, containerId: String): Status {
        val container = ContainerUtils.getContainer(context, containerId)
        val root = runtimeDirectory(container)
        val executable = root.walkTopDown().firstOrNull {
            it.isFile && it.name.equals("msedgewebview2.exe", ignoreCase = true)
        } ?: return Status(false)
        val relative = executable.parentFile?.relativeTo(root)?.invariantSeparatorsPath.orEmpty()
        val windowsPath = if (relative.isBlank() || relative == ".") {
            "C:\\\\$RUNTIME_DIR"
        } else {
            "C:\\\\$RUNTIME_DIR\\\\${relative.replace('/', '\\\\')}"
        }
        return Status(true, windowsPath)
    }

    suspend fun install(
        context: Context,
        containerId: String,
        onProgress: (Float) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val container = ContainerUtils.getContainer(context, containerId)
        check(container.runtime == Container.RUNTIME_WINE) { "WebView2 Fixed Version requires a Wine/Proton container" }
        val prefix = File(container.rootDir, ".wine")
        val driveC = File(prefix, "drive_c")
        check(driveC.isDirectory || driveC.mkdirs()) { "Could not access the selected container's Wine drive_c" }

        val cab = File(context.cacheDir, "WebView2Fixed-$VERSION-x64.cab")
        val stage = File(driveC, ".$RUNTIME_DIR.staging")
        val destination = File(driveC, RUNTIME_DIR)
        val backup = File(driveC, ".$RUNTIME_DIR.backup")
        try {
            download(cab, onProgress)
            validateCab(cab)
            stage.deleteRecursively()
            extractCab(cab, stage) { fraction -> onProgress(0.75f + fraction * 0.20f) }
            val executable = stage.walkTopDown().firstOrNull {
                it.isFile && it.name.equals("msedgewebview2.exe", ignoreCase = true)
            } ?: throw IOException("CAB extraction completed, but msedgewebview2.exe was not found")
            check(File(executable.parentFile, "msedge.dll").isFile) {
                "The extracted WebView2 runtime is incomplete (msedge.dll is missing)"
            }
            val relative = executable.parentFile!!.relativeTo(stage).invariantSeparatorsPath
            backup.deleteRecursively()
            if (destination.exists()) check(destination.renameTo(backup)) { "Could not back up the previous WebView2 runtime" }
            if (!stage.renameTo(destination)) {
                if (backup.exists()) backup.renameTo(destination)
                throw IOException("Could not move the extracted WebView2 runtime into the container")
            }
            val windowsPath = if (relative.isBlank() || relative == ".") {
                "C:\\\\$RUNTIME_DIR"
            } else {
                "C:\\\\$RUNTIME_DIR\\\\${relative.replace('/', '\\\\')}"
            }
            val updated = setEnvironmentVariable(container.getEnvVars(), "$ENV_NAME=$windowsPath")
            container.setEnvVars(updated)
            if (!container.saveDataChecked()) {
                container.setEnvVars(removeEnvironmentVariable(container.getEnvVars()))
                destination.deleteRecursively()
                if (backup.exists()) backup.renameTo(destination)
                throw IOException("Could not save WebView2 configuration for container $containerId")
            }
            backup.deleteRecursively()
            onProgress(1f)
            updated
        } catch (error: Exception) {
            stage.deleteRecursively()
            throw error
        } finally {
            cab.delete()
        }
    }

    suspend fun remove(context: Context, containerId: String): String = withContext(Dispatchers.IO) {
        val container = ContainerUtils.getContainer(context, containerId)
        val destination = runtimeDirectory(container)
        val backup = File(destination.parentFile, ".$RUNTIME_DIR.remove-backup")
        backup.deleteRecursively()
        if (destination.exists() && !destination.renameTo(backup)) {
            throw IOException("Could not remove the WebView2 runtime directory")
        }
        val previous = container.getEnvVars()
        container.setEnvVars(removeEnvironmentVariable(previous))
        if (!container.saveDataChecked()) {
            container.setEnvVars(previous)
            if (backup.exists()) backup.renameTo(destination)
            throw IOException("Could not save WebView2 removal for container $containerId")
        }
        backup.deleteRecursively()
        container.getEnvVars()
    }

    private fun runtimeDirectory(container: Container): File =
        File(File(File(container.rootDir, ".wine"), "drive_c"), RUNTIME_DIR)

    private fun setEnvironmentVariable(existing: String, assignment: String): String {
        val values = existing.split(Regex("\\s+")).filter { it.isNotBlank() }
            .filterNot { it.substringBefore('=').equals(ENV_NAME, ignoreCase = true) }
        return (values + assignment).joinToString(" ")
    }

    private fun removeEnvironmentVariable(existing: String): String =
        existing.split(Regex("\\s+")).filter { it.isNotBlank() }
            .filterNot { it.substringBefore('=').equals(ENV_NAME, ignoreCase = true) }
            .joinToString(" ")

    private fun download(destination: File, onProgress: (Float) -> Unit) {
        val connection = (URL(DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "PocketLinux-WebView2-Manager")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IOException("WebView2 download failed: HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong
            val temporary = File(destination.parentFile, destination.name + ".part")
            temporary.delete()
            var copied = 0L
            connection.inputStream.buffered().use { input ->
                FileOutputStream(temporary).buffered().use { output ->
                    val buffer = ByteArray(BLOCK_BYTES)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        if (total > 0L) onProgress((copied.toFloat() / total).coerceIn(0f, 1f) * 0.75f)
                    }
                }
            }
            check(copied > 250L * 1024 * 1024) { "Downloaded CAB is unexpectedly small or incomplete" }
            if (destination.exists()) destination.delete()
            check(temporary.renameTo(destination)) { "Could not finalize WebView2 CAB download" }
        } finally {
            connection.disconnect()
        }
    }

    private fun validateCab(cab: File) {
        cab.inputStream().use { input ->
            val signature = ByteArray(4)
            check(input.read(signature) == 4 && signature.contentEquals("MSCF".toByteArray(Charsets.US_ASCII))) {
                "Downloaded file is not a Microsoft Cabinet (CAB)"
            }
        }
    }

    private fun extractCab(cab: File, destination: File, onProgress: (Float) -> Unit) {
        check(destination.mkdirs() || destination.isDirectory) { "Could not create WebView2 extraction directory" }
        val archive = try {
            Archive.readNew()
        } catch (error: LinkageError) {
            throw IOException("CAB extraction is unavailable in this build", error)
        }
        var entries = 0
        var expanded = 0L
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray(Charsets.UTF_8))
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatCab(archive)
            Archive.readOpenFileName(archive, cab.absolutePath.toByteArray(Charsets.UTF_8), BLOCK_BYTES.toLong())
            while (true) {
                val entry = try {
                    Archive.readNextHeader(archive)
                } catch (error: ArchiveException) {
                    if (error.code == Archive.ERRNO_EOF) break else throw error
                }
                if (entry == 0L) break
                entries++
                check(entries <= MAX_ENTRIES) { "WebView2 CAB contains too many entries" }
                if (ArchiveEntry.isEncrypted(entry)) throw IOException("Encrypted CAB entries are not supported")
                val rawName = ArchiveEntry.pathnameUtf8(entry)
                    ?: ArchiveEntry.pathname(entry)?.toString(Charsets.UTF_8)
                    ?: throw IOException("CAB contains an entry without a path")
                val normalized = rawName.replace('\\', '/')
                check(!normalized.startsWith("/") && !Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
                    "CAB contains an absolute path: $rawName"
                }
                val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." }
                check(parts.isNotEmpty() && parts.none { it == ".." }) { "CAB contains an unsafe path: $rawName" }
                val output = File(destination, parts.joinToString(File.separator))
                val base = destination.canonicalFile
                check(output.canonicalFile.toPath().startsWith(base.toPath())) { "CAB entry escapes extraction directory" }
                when (ArchiveEntry.filetype(entry)) {
                    ArchiveEntry.AE_IFDIR -> check(output.mkdirs() || output.isDirectory) { "Could not create CAB directory" }
                    ArchiveEntry.AE_IFREG, 0 -> {
                        check(output.parentFile?.mkdirs() != false) { "Could not create CAB entry parent directory" }
                        FileOutputStream(output).use { stream ->
                            val buffer = ByteBuffer.allocateDirect(BLOCK_BYTES)
                            while (true) {
                                buffer.clear()
                                try {
                                    Archive.readData(archive, buffer)
                                } catch (error: ArchiveException) {
                                    if (error.code == Archive.ERRNO_EOF) break else throw error
                                }
                                val count = buffer.position()
                                if (count <= 0) break
                                expanded += count
                                check(expanded <= MAX_EXPANDED_BYTES) { "WebView2 CAB expands beyond the safety limit" }
                                buffer.flip()
                                while (buffer.hasRemaining()) stream.channel.write(buffer)
                            }
                        }
                    }
                    else -> throw IOException("CAB contains an unsupported entry type: $rawName")
                }
                onProgress((entries.toFloat() / MAX_ENTRIES).coerceIn(0f, 1f))
            }
            check(entries > 0 && expanded > 0L) { "WebView2 CAB did not contain extractable files" }
        } finally {
            runCatching { Archive.readClose(archive) }
            runCatching { Archive.readFree(archive) }
        }
    }
}
