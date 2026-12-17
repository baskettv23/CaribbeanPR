package com.caribbeanpr.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.formatSize
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.updater.DownloadState
import com.caribbeanpr.updater.UpdateInfo
import kotlinx.coroutines.launch
import java.io.File

private sealed interface UpdatePhase {
    data object Checking : UpdatePhase
    data class UpToDate(val info: UpdateInfo) : UpdatePhase
    data class Available(val info: UpdateInfo) : UpdatePhase
    data class Downloading(val info: UpdateInfo, val progress: Float, val done: Long, val total: Long) : UpdatePhase
    data class Ready(val info: UpdateInfo, val file: File) : UpdatePhase
    data class Error(val message: String) : UpdatePhase
}

/**
 * Flujo del botón ACTUALIZAR APLICACIÓN: consulta GitHub, compara versiones, muestra
 * novedades y tamaño, descarga verificando SHA-256 y abre el instalador con confirmación.
 */
@Composable
fun UpdateDialog(onClose: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<UpdatePhase>(UpdatePhase.Checking) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        phase = UpdatePhase.Checking
        phase = when (val r = container.updater.check()) {
            is Outcome.Ok -> if (r.value.isNewer) UpdatePhase.Available(r.value) else UpdatePhase.UpToDate(r.value)
            is Outcome.Err -> UpdatePhase.Error(r.message)
        }
    }

    fun startDownload(info: UpdateInfo) {
        scope.launch {
            phase = UpdatePhase.Downloading(info, 0f, 0, info.sizeBytes)
            container.updater.download(info).collect { state ->
                phase = when (state) {
                    is DownloadState.Progress -> UpdatePhase.Downloading(info, state.fraction, state.downloaded, state.total)
                    is DownloadState.Ready -> UpdatePhase.Ready(info, state.file)
                    is DownloadState.Failed -> UpdatePhase.Error(state.message)
                }
            }
        }
    }

    fun install(file: File) {
        try {
            if (container.updater.needsInstallPermission()) {
                context.toast("Permite \"Instalar apps desconocidas\" para CaribbeanPR y vuelve a pulsar Instalar.")
                context.startActivity(container.updater.installPermissionIntent())
            } else {
                context.startActivity(container.updater.installIntent(file))
            }
        } catch (e: Exception) {
            context.toast("No se pudo abrir el instalador: ${e.message}")
        }
    }

    val current = phase
    AlertDialog(
        onDismissRequest = { if (current !is UpdatePhase.Downloading) onClose() },
        title = { Text("Actualizar aplicación") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (current) {
                    UpdatePhase.Checking -> {
                        Text("Consultando el repositorio oficial en GitHub…")
                        Spacer(Modifier.height(16.dp))
                        CircularProgressIndicator()
                    }
                    is UpdatePhase.UpToDate -> Text(
                        "Ya tienes la última versión.\n\nInstalada: ${current.info.installedVersion}\nPublicada: ${current.info.version}",
                    )
                    is UpdatePhase.Available -> {
                        val info = current.info
                        Text("Nueva versión ${info.version}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("Instalada: ${info.installedVersion}")
                        Text("Tamaño de descarga: ${formatSize(info.sizeBytes)}")
                        info.publishedAt?.let { Text("Publicada: $it") }
                        Text(
                            if (info.sha256 != null) "Integridad: se verificará con SHA-256" else "Aviso: esta versión no trae huella SHA-256",
                            color = if (info.sha256 != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Novedades", fontWeight = FontWeight.SemiBold)
                        Text(info.notes)
                    }
                    is UpdatePhase.Downloading -> {
                        Text("Descargando ${current.info.version}…")
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { current.progress }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text("${formatSize(current.done)} de ${formatSize(current.total)}")
                    }
                    is UpdatePhase.Ready -> Text(
                        "Descarga completa y verificada (SHA-256 ✓).\n\n¿Instalar la versión ${current.info.version}? Android te pedirá confirmación.",
                    )
                    is UpdatePhase.Error -> Text("No se pudo completar la actualización:\n\n${current.message}", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when (current) {
                is UpdatePhase.Available -> TextButton(onClick = { startDownload(current.info) }, enabled = current.info.sha256 != null) { Text("Descargar") }
                is UpdatePhase.Ready -> TextButton(onClick = { install(current.file) }) { Text("Instalar") }
                is UpdatePhase.Error -> TextButton(onClick = { attempt++ }) { Text("Reintentar") }
                else -> Unit
            }
        },
        dismissButton = {
            if (current !is UpdatePhase.Downloading) TextButton(onClick = onClose) { Text("Cerrar") }
        },
    )
}
