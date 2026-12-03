package com.tinaut1986.porkilo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.window.DialogProperties
import com.tinaut1986.porkilo.R
import com.tinaut1986.porkilo.update.ApkInstaller
import com.tinaut1986.porkilo.update.UpdateError
import com.tinaut1986.porkilo.update.UpdateLogic
import com.tinaut1986.porkilo.update.UpdateUiState

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onInstall: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit
) {
    val release = state.available ?: return
    val context = LocalContext.current
    val green = Color(0xFF2E7D32)
    val changes = UpdateLogic.changelogLines(release.body)

    AlertDialog(
        onDismissRequest = { if (!state.downloading) onLater() },
        properties = DialogProperties(dismissOnClickOutside = !state.downloading),
        icon = { Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = green) },
        title = { Text(stringResource(R.string.update_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
            ) {
                Text(stringResource(R.string.update_dialog_message, release.version, state.installedVersion))
                if (release.isPrerelease) {
                    Text(
                        stringResource(R.string.update_dialog_beta_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE65100)
                    )
                }
                if (changes.isNotEmpty()) {
                    Text(stringResource(R.string.update_dialog_changes), fontWeight = FontWeight.Bold, color = green)
                    changes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (state.downloading) {
                    if (state.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { state.progress },
                            color = green,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            stringResource(R.string.update_downloading, (state.progress * 100).toInt()),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        LinearProgressIndicator(color = green, modifier = Modifier.fillMaxWidth())
                    }
                }
                when (val error = state.error) {
                    UpdateError.NeedsPermission -> Text(
                        stringResource(R.string.update_permission_needed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    UpdateError.Download -> Text(
                        stringResource(R.string.update_download_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    is UpdateError.Install -> Text(
                        stringResource(R.string.update_install_failed, error.message),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    null -> Unit
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !state.downloading,
                onClick = {
                    if (state.error == UpdateError.NeedsPermission && !ApkInstaller.canInstall(context)) {
                        context.startActivity(ApkInstaller.unknownSourcesSettingsIntent(context))
                    } else {
                        onInstall()
                    }
                }
            ) {
                Text(
                    stringResource(
                        if (state.error == UpdateError.NeedsPermission && !ApkInstaller.canInstall(context))
                            R.string.update_open_settings
                        else
                            R.string.update_dialog_install
                    ),
                    color = green,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row {
                TextButton(enabled = !state.downloading, onClick = onSkip) {
                    Text(stringResource(R.string.update_dialog_skip), color = Color.Gray)
                }
                TextButton(enabled = !state.downloading, onClick = onLater) {
                    Text(stringResource(R.string.update_dialog_later), color = green)
                }
            }
        }
    )
}
