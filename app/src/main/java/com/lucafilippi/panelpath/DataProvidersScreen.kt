package com.lucafilippi.panelpath

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.ComicProvider
import com.lucafilippi.panelpath.data.ProviderLogin
import com.lucafilippi.panelpath.data.ProviderStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun DataProvidersScreen(vm: PanelViewModel, initialEdit: ComicProvider?, onBack: () -> Unit) {
    val prefs by vm.providerPreferences.collectAsStateWithLifecycle()
    val connections by vm.providerConnections.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    var editing by remember { mutableStateOf(initialEdit) }
    var guide by remember { mutableStateOf<ComicProvider?>(null) }
    var confirming by remember { mutableStateOf<ComicProvider?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.ui_back)) }
            Text(stringResource(R.string.provider_settings), style = MaterialTheme.typography.headlineMedium)
        }
        EditorialPanel {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.provider_fallback), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.provider_fallback_detail), color = PanelPalette.muted)
                }
                Switch(checked = prefs.fallback, onCheckedChange = { vm.changeProviderPreferences(prefs.copy(fallback = it)) })
            }
        }

        prefs.order.forEachIndexed { index, provider ->
            val connection = connections.getValue(provider)
            val status = when (connection.status) {
                ProviderStatus.NOT_CONFIGURED -> R.string.provider_not_configured
                ProviderStatus.UNTESTED -> R.string.provider_untested
                ProviderStatus.GUEST -> R.string.provider_guest
                ProviderStatus.CONNECTED -> R.string.provider_connected
                ProviderStatus.INVALID_CREDENTIALS -> R.string.provider_invalid
                ProviderStatus.RATE_LIMIT -> R.string.provider_limited
                ProviderStatus.UNAVAILABLE -> R.string.provider_unavailable
            }
            fun move(distance: Int) {
                val order = prefs.order.toMutableList()
                order.removeAt(index)
                order.add(index + distance, provider)
                vm.changeProviderPreferences(prefs.copy(order = order))
            }
            Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(provider.label, style = MaterialTheme.typography.titleLarge)
                    Text(if (index == 0) stringResource(R.string.provider_priority_primary)
                        else stringResource(R.string.provider_priority_secondary, index + 1), color = PanelPalette.accent)
                    if (provider == ComicProvider.GCD) Text(stringResource(R.string.provider_gcd_recommended), color = PanelPalette.muted)
                    Text(stringResource(status), style = MaterialTheme.typography.bodyMedium)
                    if (provider == ComicProvider.METRON && vm.hasLegacyMetronToken()) {
                        Text(stringResource(R.string.provider_legacy_metron), color = PanelPalette.muted)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { editing = provider }, enabled = !busy) {
                            Text(stringResource(if (connection.configured) R.string.provider_edit else R.string.provider_configure))
                        }
                        OutlinedButton(onClick = { vm.testProvider(provider) },
                            enabled = !busy && (connection.configured || provider == ComicProvider.GCD)) {
                            Text(stringResource(R.string.ui_test_connection_580f6))
                        }
                        if (provider == ComicProvider.GCD) TextButton(enabled = !busy, onClick = {
                            val useGuest = !connection.configured || !prefs.gcdGuest
                            vm.changeProviderPreferences(prefs.copy(gcdGuest = useGuest))
                            vm.testProvider(provider)
                        }) {
                            Text(stringResource(if (connection.configured && prefs.gcdGuest)
                                R.string.provider_sign_in else R.string.provider_use_guest))
                        }
                        if (connection.configured) TextButton(onClick = { confirming = provider }, enabled = !busy) {
                            Text(stringResource(R.string.provider_remove))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (index > 0) TextButton(onClick = { move(-1) }) { Text(stringResource(R.string.provider_up)) }
                        if (index < prefs.order.lastIndex) TextButton(onClick = { move(1) }) { Text(stringResource(R.string.provider_down)) }
                        TextButton(onClick = { guide = provider }) { Text(stringResource(R.string.provider_guide)) }
                        TextButton(onClick = { uri.openUri(provider.website()) }) { Text(stringResource(R.string.provider_site)) }
                    }
                }
            }
        }

        SectionHeading(stringResource(R.string.provider_licenses))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.provider_metron_credit))
            Text(stringResource(R.string.provider_gcd_credit))
            Text(stringResource(R.string.provider_vine_credit))
        }
    }
    editing?.let { provider ->
        ProviderCredentialDialog(provider, busy, onDismiss = { editing = null }, onSave = { login, result ->
            vm.testProvider(provider, login) { error ->
                result(error)
                if (error == null) editing = null
            }
        })
    }
    guide?.let { provider ->
        val resource = when (provider) {
            ComicProvider.METRON -> R.string.provider_metron_guide
            ComicProvider.GCD -> R.string.provider_gcd_guide
            ComicProvider.COMIC_VINE -> R.string.provider_vine_guide
        }
        AlertDialog(onDismissRequest = { guide = null }, title = { Text(provider.label) },
            text = { Text(stringResource(resource)) },
            dismissButton = {
                TextButton(onClick = { uri.openUri(provider.website()) }) { Text(stringResource(R.string.provider_site)) }
            },
            confirmButton = { TextButton(onClick = { guide = null }) { Text(stringResource(R.string.close_action)) } })
    }
    confirming?.let { provider ->
        AlertDialog(onDismissRequest = { confirming = null }, title = { Text(stringResource(R.string.provider_remove)) },
            text = { Text(stringResource(R.string.provider_remove_confirm, provider.label)) },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.ui_cancel)) } },
            confirmButton = {
                TextButton(onClick = { vm.removeCredentials(provider); confirming = null }) {
                    Text(stringResource(R.string.provider_remove))
                }
            })
    }
}

@Composable private fun ProviderCredentialDialog(
    provider: ComicProvider,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (ProviderLogin, (String?) -> Unit) -> Unit
) {
    // No rememberSaveable for credentials. They should never enter an Android saved-state bundle.
    var username by remember(provider) { mutableStateOf("") }
    var secret by remember(provider) { mutableStateOf("") }
    var error by remember(provider) { mutableStateOf<String?>(null) }
    val usesKey = provider == ComicProvider.COMIC_VINE
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(provider.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!usesKey) OutlinedTextField(username, { username = it; error = null },
                    label = { Text(stringResource(if (provider == ComicProvider.GCD) R.string.provider_email else R.string.provider_username)) },
                    keyboardOptions = KeyboardOptions(keyboardType = if (provider == ComicProvider.GCD) KeyboardType.Email else KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
                OutlinedTextField(secret, { secret = it; error = null },
                    label = { Text(stringResource(if (usesKey) R.string.provider_key else R.string.provider_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && secret.isNotBlank() && (usesKey || (username.isNotBlank() && ':' !in username)),
                onClick = { onSave(ProviderLogin(username.trim(), if (usesKey) secret.trim() else secret)) { error = it } }
            ) { Text(stringResource(R.string.ui_validate_and_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.ui_cancel)) }
        })
}

internal fun ComicProvider.website() = when (this) {
    ComicProvider.METRON -> "https://metron.cloud/"
    ComicProvider.GCD -> "https://www.comics.org/"
    ComicProvider.COMIC_VINE -> "https://comicvine.gamespot.com/api/"
}
