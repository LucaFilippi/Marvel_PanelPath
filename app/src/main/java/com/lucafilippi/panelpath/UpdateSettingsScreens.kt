package com.lucafilippi.panelpath

import android.content.ActivityNotFoundException
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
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

@Composable internal fun NotificationsScreen(session: UniverseSession, onBack: () -> Unit) {
    val context = LocalContext.current
    val reminders = session.reminders
    var prefs by remember { mutableStateOf(reminders.preferences) }
    var allowed by remember { mutableStateOf(reminders.canNotify()) }
    var testResult by remember { mutableStateOf<Int?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = reminders.canNotify()
        session.remindersChanged()
    }
    LifecycleResumeEffect(reminders) {
        allowed = reminders.canNotify()
        onPauseOrDispose { }
    }
    fun requestPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!allowed) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    fun update(value: ReminderPreferences) {
        prefs = value
        reminders.save(value)
        testResult = null
        session.remindersChanged()
    }
    SettingsPage(stringResource(R.string.notifications_title), onBack) {
        EditorialPanel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.NotificationsNone, null, tint = PanelPalette.accent, modifier = Modifier.size(32.dp))
                Text(stringResource(R.string.reminder_channel), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.reminder_intro), color = PanelPalette.muted)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                ReminderSwitch(R.string.notifications_allow, R.string.reminder_allow_detail, prefs.enabled) {
                    update(prefs.copy(enabled = it))
                    if (it) requestPermission()
                }
                HorizontalDivider(color = PanelPalette.border)
                ReminderSwitch(R.string.reminder_smart, R.string.reminder_smart_detail, prefs.smart, prefs.enabled) {
                    update(prefs.copy(smart = it))
                }
                HorizontalDivider(color = PanelPalette.border)
                ReminderSwitch(R.string.reminder_evening, R.string.reminder_evening_detail, prefs.evening, prefs.enabled) {
                    update(prefs.copy(evening = it))
                }
            }
        }
        if (prefs.enabled && !allowed) {
            Text(stringResource(R.string.reminder_permission_needed), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) {
                Text(stringResource(R.string.reminder_android_settings))
            }
        }
        Button(onClick = {
            allowed = reminders.canNotify()
            testResult = if (reminders.sendTest()) R.string.reminder_test_sent else R.string.reminder_permission_needed
            if (!allowed) requestPermission()
        }, enabled = prefs.enabled, colors = panelActionColors(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.reminder_test_action))
        }
        testResult?.let { Text(stringResource(it), color = PanelPalette.muted) }
        SectionHeading(stringResource(R.string.notifications_coming_soon))
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                listOf(R.string.notifications_updates, R.string.notifications_goals, R.string.notifications_news).forEachIndexed { index, label ->
                    if (index > 0) HorizontalDivider(color = PanelPalette.border)
                    ReminderSwitch(label, R.string.notifications_coming_soon, false, false) { }
                }
            }
        }
    }
}

@Composable private fun ReminderSwitch(title: Int, detail: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val label = stringResource(title)
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = if (enabled) PanelPalette.ink else PanelPalette.muted)
            Text(stringResource(detail), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label })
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
