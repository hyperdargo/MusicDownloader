package com.hyperdargo.musicdownloader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hyperdargo.musicdownloader.UpdateState
import com.hyperdargo.musicdownloader.Updater

/** Asks before updating, shows download progress, then hands the APK to the system installer. */
@Composable
fun UpdateDialog() {
    val ctx = LocalContext.current
    val state by Updater.state.collectAsStateWithLifecycle()
    var needsPermission by remember { mutableStateOf(false) }

    when (val s = state) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = Updater::dismiss,
            title = { Text("Update available") },
            text = {
                Text("MusicDownloader ${s.update.versionName} is ready. You have ${Updater.installedVersion(ctx).second}. Update now?")
            },
            confirmButton = { TextButton(onClick = { Updater.download(ctx, s.update) }) { Text("Update", color = Accent) } },
            dismissButton = { TextButton(onClick = Updater::dismiss) { Text("Later", color = Muted) } },
        )

        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading update") },
            text = {
                Column {
                    Text("Version ${s.update.versionName} · ${s.progress.toInt()}%")
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { s.progress / 100f },
                        modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Surface3,
                    )
                }
            },
            confirmButton = {},
        )

        is UpdateState.ReadyToInstall -> {
            // Open the installer straight away; the button is there for after granting permission.
            LaunchedEffect(s.apk) { needsPermission = !Updater.install(ctx, s.apk) }
            AlertDialog(
                onDismissRequest = Updater::dismiss,
                title = { Text("Install update") },
                text = {
                    Text(
                        if (needsPermission) "Allow \"Install unknown apps\" for MusicDownloader, then come back and tap Install."
                        else "Confirm the install in the window Android shows. Your downloads and settings are kept."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { needsPermission = !Updater.install(ctx, s.apk) }) { Text("Install", color = Accent) }
                },
                dismissButton = { TextButton(onClick = Updater::dismiss) { Text("Later", color = Muted) } },
            )
        }

        is UpdateState.Failed -> if (s.update != null) AlertDialog(
            onDismissRequest = Updater::dismiss,
            title = { Text("Update failed") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = { Updater.download(ctx, s.update) }) { Text("Try again", color = Accent) } },
            dismissButton = { TextButton(onClick = Updater::dismiss) { Text("Close", color = Muted) } },
        )

        else -> {}
    }
}

/** Settings row: current version and a manual "Check for updates". */
@Composable
fun AppUpdateSection() {
    val ctx = LocalContext.current
    val state by Updater.state.collectAsStateWithLifecycle()
    val (_, versionName) = remember { Updater.installedVersion(ctx) }
    val status = when (val s = state) {
        UpdateState.Checking -> "Checking…"
        UpdateState.UpToDate -> "You have the latest version."
        is UpdateState.Failed -> if (s.update == null) s.message else null
        else -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Version $versionName", fontWeight = FontWeight.SemiBold)
            Text(
                status ?: "Updates come from GitHub releases.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }
        OutlinedButton(onClick = { Updater.check(ctx, manual = true) }, enabled = state != UpdateState.Checking) {
            Text("Check for updates")
        }
    }
}
