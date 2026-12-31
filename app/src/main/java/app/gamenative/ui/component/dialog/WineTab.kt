package app.gamenative.ui.component.dialog

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.launch
import app.gamenative.utils.WebView2FixedRuntime
import androidx.compose.ui.res.stringResource
import app.gamenative.R
import app.gamenative.ui.component.settings.SettingsListDropdown
import app.gamenative.ui.component.settings.SettingsListDropdownSearchable
import app.gamenative.ui.theme.settingsTileColors
import app.gamenative.ui.theme.settingsTileColorsAlt
import com.alorma.compose.settings.ui.SettingsGroup
import app.gamenative.ui.component.settings.SettingsSwitch
import com.winlator.core.StringUtils

@Composable
fun WineTabContent(state: ContainerConfigState, containerId: String? = null) {
    val config = state.config.value
    val gpuCardsValues = state.gpuCards.values.toList()
    SettingsGroup() {
        SettingsListDropdownSearchable(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.renderer)) },
            value = state.gpuNameIndex.value,
            items = state.gpuCards.values.map { it.name },
            onItemSelected = {
                state.gpuNameIndex.value = it
                val cfg = com.winlator.core.KeyValueSet(config.graphicsDriverConfig)
                cfg.put("gpuName", gpuCardsValues[it].name)
                state.config.value = config.copy(
                    videoPciDeviceID = gpuCardsValues[it].deviceId,
                    graphicsDriverConfig = cfg.toString()
                )
            },
        )
        SettingsListDropdownSearchable(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.gpu_name)) },
            value = state.gpuNameIndex.value,
            items = state.gpuCards.values.map { it.name },
            onItemSelected = {
                state.gpuNameIndex.value = it
                state.config.value = config.copy(videoPciDeviceID = gpuCardsValues[it].deviceId)
            },
        )
        SettingsListDropdown(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.offscreen_rendering_mode)) },
            value = state.renderingModeIndex.value,
            items = state.renderingModes,
            onItemSelected = {
                state.renderingModeIndex.value = it
                state.config.value = config.copy(offScreenRenderingMode = state.renderingModes[it].lowercase())
            },
        )
        SettingsListDropdown(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.video_memory_size)) },
            value = state.videoMemIndex.value,
            items = state.videoMemSizes,
            onItemSelected = {
                state.videoMemIndex.value = it
                state.config.value = config.copy(videoMemorySize = StringUtils.parseNumber(state.videoMemSizes[it]))
            },
        )
        SettingsSwitch(
            colors = settingsTileColorsAlt(),
            title = { Text(text = stringResource(R.string.enable_csmt)) },
            state = config.csmt,
            onCheckedChange = { state.config.value = config.copy(csmt = it) },
        )
        SettingsSwitch(
            colors = settingsTileColorsAlt(),
            title = { Text(text = stringResource(R.string.enable_strict_shader_math)) },
            state = config.strictShaderMath,
            onCheckedChange = { state.config.value = config.copy(strictShaderMath = it) },
        )
        SettingsListDropdown(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.mouse_warp_override)) },
            value = state.mouseWarpIndex.value,
            items = state.mouseWarps,
            onItemSelected = {
                state.mouseWarpIndex.value = it
                state.config.value = config.copy(mouseWarpOverride = state.mouseWarps[it].lowercase())
            },
        )
    }
    if (!containerId.isNullOrBlank()) {
        WebView2RuntimeSettings(containerId, state)
    }
}

@Composable
private fun WebView2RuntimeSettings(containerId: String, state: ContainerConfigState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember(containerId) { mutableStateOf(false) }
    var busy by remember(containerId) { mutableStateOf(false) }
    var progress by remember(containerId) { mutableStateOf(0f) }
    var status by remember(containerId) { mutableStateOf("Checking WebView2 runtime…") }

    LaunchedEffect(containerId) {
        runCatching { WebView2FixedRuntime.status(context, containerId) }
            .onSuccess {
                installed = it.installed
                status = if (it.installed) "WebView2 Fixed Version ${WebView2FixedRuntime.VERSION} is installed for this container."
                    else "WebView2 Fixed Version is not installed."
            }
            .onFailure { status = it.message ?: "Could not inspect this container." }
    }

    SettingsGroup {
        Text("Microsoft WebView2 Fixed Version (x64)", style = MaterialTheme.typography.titleSmall)
        Text(status, style = MaterialTheme.typography.bodySmall)
        Text("Downloaded and extracted inside this container. Does not install into Wine/Proton or modify the registry.", style = MaterialTheme.typography.bodySmall)
        if (busy) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
        }
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    progress = 0f
                    status = "Downloading WebView2 Fixed Version…"
                    try {
                        val envVars = WebView2FixedRuntime.install(context, containerId) { progress = it }
                        state.config.value = state.config.value.copy(envVars = envVars)
                        installed = true
                        status = "WebView2 Fixed Version is installed and enabled for this container."
                    } catch (error: Exception) {
                        status = error.message ?: "WebView2 installation failed."
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator()
            else Text(if (installed) "Download / update WebView2" else "Download and install WebView2")
        }
        if (installed) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val envVars = WebView2FixedRuntime.remove(context, containerId)
                            state.config.value = state.config.value.copy(envVars = envVars)
                            installed = false
                            status = "WebView2 runtime and its container environment variable were removed."
                        } catch (error: Exception) {
                            status = error.message ?: "Could not remove WebView2."
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Remove WebView2 from this container") }
        }
    }
}
