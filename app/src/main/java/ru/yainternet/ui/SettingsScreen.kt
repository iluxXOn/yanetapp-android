package ru.yainternet.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.yainternet.BuildConfig
import ru.yainternet.R
import ru.yainternet.ui.theme.Lime
import ru.yainternet.ui.theme.Orange
import ru.yainternet.ui.theme.TextMuted

@Composable
fun SettingsScreen(
    xrayVersion: String,
    extras: UiExtras,
    onCheckUpdate: () -> Unit,
    onDownload: (ru.yainternet.update.UpdateChecker.Release) -> Unit,
    onDismissUpdate: () -> Unit,
    onRefreshAll: () -> Unit,
    onReconnect: () -> Unit,
    onResetTunnel: () -> Unit,
    onResetSettings: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<ResetKind?>(null) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle(stringResource(R.string.tab_settings))

        SectionLabel(stringResource(R.string.section_connection))
        BrandCard {
            NavRow(R.drawable.ic_ya_shield, stringResource(R.string.always_on), stringResource(R.string.always_on_hint)) {
                runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            }
            CardDivider()
            NavRow(R.drawable.ic_ya_refresh, stringResource(R.string.refresh_all), stringResource(R.string.refresh_all_hint), onRefreshAll)
        }

        SectionLabel(stringResource(R.string.section_trouble))
        BrandCard {
            NavRow(R.drawable.ic_ya_refresh, stringResource(R.string.reconnect), stringResource(R.string.reconnect_hint), onReconnect)
            CardDivider()
            NavRow(R.drawable.ic_ya_power, stringResource(R.string.reset_tunnel), stringResource(R.string.reset_tunnel_hint)) {
                confirm = ResetKind.Tunnel
            }
            CardDivider()
            NavRow(R.drawable.ic_ya_nav_settings, stringResource(R.string.reset_settings), stringResource(R.string.reset_settings_hint)) {
                confirm = ResetKind.Settings
            }
            CardDivider()
            NavRow(R.drawable.ic_ya_trash, stringResource(R.string.reset_all), stringResource(R.string.reset_all_hint)) {
                confirm = ResetKind.All
            }
        }

        SectionLabel(stringResource(R.string.section_app))
        BrandCard {
            NavRow(
                R.drawable.ic_ya_download,
                stringResource(R.string.check_updates),
                stringResource(R.string.version_line, BuildConfig.VERSION_NAME, xrayVersion.ifBlank { "—" }),
                onCheckUpdate,
            )
        }
    }

    confirm?.let { kind ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(kind.title)) },
            text = { Text(stringResource(R.string.reset_keeps_subscriptions), color = TextMuted, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    when (kind) {
                        ResetKind.Tunnel -> onResetTunnel()
                        ResetKind.Settings -> onResetSettings()
                        ResetKind.All -> onResetAll()
                    }
                    confirm = null
                }) { Text(stringResource(R.string.reset), color = Orange) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    when (val update = extras.updateState) {
        UpdateState.Idle -> Unit
        UpdateState.Checking -> Unit
        UpdateState.UpToDate -> InfoDialog(stringResource(R.string.up_to_date), onDismissUpdate)
        UpdateState.Failed -> InfoDialog(stringResource(R.string.update_failed), onDismissUpdate)
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = onDismissUpdate,
            title = { Text(stringResource(R.string.update_available, update.release.version)) },
            text = { Text(update.release.notes.ifBlank { stringResource(R.string.update_default_notes) }, color = TextMuted, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { onDownload(update.release) }) { Text(stringResource(R.string.download_install)) } },
            dismissButton = { TextButton(onClick = onDismissUpdate) { Text(stringResource(R.string.later)) } },
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.downloading)) },
            text = { LinearProgressIndicator(progress = { update.progress }, color = Lime) },
            confirmButton = {},
        )
    }
}

private enum class ResetKind(val title: Int) {
    Tunnel(R.string.reset_tunnel_q),
    Settings(R.string.reset_settings_q),
    All(R.string.reset_all_q),
}

@Composable
private fun InfoDialog(text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
