package com.elghazaly.grably.update

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.elghazaly.grably.core.designsystem.ltr
import com.elghazaly.grably.core.designsystem.strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Manual "Check for updates" trigger from Settings → About. */
object UpdateManualCheck {
    var requested by mutableStateOf(0)
    fun request() { requested++ }
}

private sealed interface UpdateUi {
    data object Idle : UpdateUi
    data class Available(val info: Updater.UpdateInfo) : UpdateUi
    data class Downloading(val info: Updater.UpdateInfo, val progress: Float) : UpdateUi
    data class NeedPermission(val file: File) : UpdateUi
}

/**
 * Startup update check (throttled daily inside [Updater]) + update dialog.
 * Copy comes from the app strings, so it flips with the language toggle.
 */
@Composable
fun UpdateHost() {
    val str = strings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ui by remember { mutableStateOf<UpdateUi>(UpdateUi.Idle) }
    var pendingInstall by remember { mutableStateOf<File?>(null) }

    fun startDownload(info: Updater.UpdateInfo) {
        ui = UpdateUi.Downloading(info, 0f)
        scope.launch {
            try {
                val file = Updater.download(context, info) { p ->
                    ui = UpdateUi.Downloading(info, p)
                }
                if (Updater.canInstall(context)) {
                    ui = UpdateUi.Idle
                    Updater.install(context, file)
                } else {
                    pendingInstall = file
                    ui = UpdateUi.NeedPermission(file)
                }
            } catch (e: Exception) {
                ui = UpdateUi.Idle
                Toast.makeText(context, str.updateFailed, Toast.LENGTH_LONG).show()
            }
        }
    }

    // Startup check, shortly after launch so it never blocks the first screen.
    LaunchedEffect(Unit) {
        delay(2500)
        when (val r = Updater.check(context)) {
            is Updater.CheckResult.Available -> ui = UpdateUi.Available(r.info)
            else -> Unit // up to date / throttled / offline: stay silent
        }
    }

    // Manual check from Settings → About: always answers, even when up to date.
    LaunchedEffect(UpdateManualCheck.requested) {
        if (UpdateManualCheck.requested == 0) return@LaunchedEffect
        Toast.makeText(context, str.checkingUpdates, Toast.LENGTH_SHORT).show()
        when (val r = Updater.check(context, force = true)) {
            is Updater.CheckResult.Available -> ui = UpdateUi.Available(r.info)
            is Updater.CheckResult.UpToDate ->
                Toast.makeText(context, str.upToDate, Toast.LENGTH_SHORT).show()
            else ->
                Toast.makeText(context, str.updateCheckFailed, Toast.LENGTH_SHORT).show()
        }
    }

    // Returning from the install-permission settings: continue the update by itself.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val file = pendingInstall
                if (file != null && Updater.canInstall(context)) {
                    pendingInstall = null
                    ui = UpdateUi.Idle
                    Updater.install(context, file)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when (val state = ui) {
        is UpdateUi.Idle -> Unit
        is UpdateUi.Available -> AlertDialog(
            onDismissRequest = { ui = UpdateUi.Idle },
            title = { Text("${str.updateAvailable} · ${state.info.version}") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    if (state.info.sizeBytes > 0) {
                        Text(
                            ltr("%.1f MB".format(state.info.sizeBytes / 1048576.0)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (state.info.notes.isNotBlank()) {
                        Text(state.info.notes, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { startDownload(state.info) }) {
                    Text(str.updateNow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    Updater.skipVersion(context, state.info.version)
                    ui = UpdateUi.Idle
                }) { Text(str.later) }
            },
        )
        is UpdateUi.Downloading -> AlertDialog(
            onDismissRequest = { },
            title = { Text("${str.downloadingUpdate} ${state.info.version}") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${(state.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { },
        )
        is UpdateUi.NeedPermission -> AlertDialog(
            onDismissRequest = { ui = UpdateUi.Idle },
            title = { Text(str.installPermissionTitle) },
            text = { Text(str.installPermissionBody) },
            confirmButton = {
                TextButton(onClick = { Updater.openInstallPermissionSettings(context) }) {
                    Text(str.openSettings, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { ui = UpdateUi.Idle }) { Text(str.later) }
            },
        )
    }
}
