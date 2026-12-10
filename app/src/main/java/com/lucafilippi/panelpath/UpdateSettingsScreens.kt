package com.lucafilippi.panelpath

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.UpdateState
import com.lucafilippi.panelpath.data.UpdateStatus
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable internal fun UpdatesScreen(vm: UpdateViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    UpdatesContent(state, vm::check, onBack)
}

@Composable internal fun UpdatesContent(state: UpdateState, onCheck: () -> Unit, onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale) }
    var openFailed by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.retryAt) {
        now = System.currentTimeMillis()
        while (now < state.retryAt) { delay(1000); now = System.currentTimeMillis() }
    }
    SettingsPage(stringResource(R.string.updates_title), onBack) {
        EditorialPanel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.SystemUpdate, null, tint = PanelPalette.accent, modifier = Modifier.size(32.dp))
                Text(stringResource(R.string.brand_release_name), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.updates_intro), color = PanelPalette.muted)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                UpdateDetail(stringResource(R.string.updates_installed), BuildConfig.VERSION_NAME)
                UpdateDetail(stringResource(R.string.updates_latest), state.release?.tag ?: stringResource(R.string.updates_unknown))
                UpdateDetail(stringResource(R.string.updates_channel), stringResource(R.string.updates_beta))
                UpdateDetail(stringResource(R.string.updates_last_checked),
                    state.lastChecked?.let { formatter.format(Date(it)) } ?: stringResource(R.string.updates_never))
            }
        }
        val statusText = when (state.status) {
            UpdateStatus.WAITING -> R.string.updates_waiting
            UpdateStatus.CHECKING -> R.string.updates_checking
            UpdateStatus.CURRENT -> R.string.updates_current
            UpdateStatus.AVAILABLE -> R.string.updates_available
            UpdateStatus.NO_APK -> R.string.updates_no_apk
            UpdateStatus.CONNECTION_ERROR -> R.string.updates_connection_error
            UpdateStatus.GITHUB_ERROR -> R.string.updates_github_error
            UpdateStatus.RATE_LIMIT -> R.string.updates_rate_limit
        }
        Text(stringResource(statusText), style = MaterialTheme.typography.titleMedium,
            color = if (state.status in setOf(UpdateStatus.CONNECTION_ERROR, UpdateStatus.GITHUB_ERROR, UpdateStatus.RATE_LIMIT))
                MaterialTheme.colorScheme.error else PanelPalette.ink)
        if (state.status == UpdateStatus.CHECKING) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (now < state.retryAt) Text(stringResource(R.string.updates_retry_at, formatter.format(Date(state.retryAt))), color = PanelPalette.muted)
        Button(onClick = onCheck, enabled = state.status != UpdateStatus.CHECKING && now >= state.retryAt,
            colors = panelActionColors(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.updates_check))
        }
        state.release?.let { release ->
            SectionHeading(stringResource(R.string.updates_changelog))
            EditorialPanel {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(release.title, style = MaterialTheme.typography.titleLarge)
                    // Display the remote text as text; never execute HTML or embedded links.
                    Text(release.changelog.ifBlank { stringResource(R.string.updates_no_changelog) }, color = PanelPalette.muted)
                }
            }
            if (state.status == UpdateStatus.AVAILABLE && release.apkUrl != null) {
                Button(onClick = {
                    openFailed = false
                    try { uri.openUri(release.apkUrl) }
                    catch (_: ActivityNotFoundException) { openFailed = true }
                    catch (_: IllegalArgumentException) { openFailed = true }
                }, colors = panelActionColors(), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.updates_download))
                }
                Text(stringResource(R.string.updates_manual_install), color = PanelPalette.muted)
            }
        }
        if (openFailed) Text(stringResource(R.string.updates_open_error), color = MaterialTheme.colorScheme.error)
    }
}

@Composable private fun UpdateDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = PanelPalette.muted, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable internal fun NotificationsScreen(onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.notifications_title), onBack) {
        EditorialPanel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.NotificationsNone, null, tint = PanelPalette.accent, modifier = Modifier.size(32.dp))
                Text(stringResource(R.string.notifications_coming_soon), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.notifications_future), color = PanelPalette.muted)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                listOf(R.string.notifications_allow, R.string.notifications_updates, R.string.notifications_reminders,
                    R.string.notifications_goals, R.string.notifications_news).forEachIndexed { index, label ->
                    if (index > 0) HorizontalDivider(color = PanelPalette.border)
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(label), modifier = Modifier.weight(1f), color = PanelPalette.muted)
                        Switch(checked = false, onCheckedChange = {}, enabled = false)
                    }
                }
            }
        }
    }
}

@Composable private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.ui_back)) }
            Text(title, style = MaterialTheme.typography.headlineMedium)
        }
        content()
    }
}
