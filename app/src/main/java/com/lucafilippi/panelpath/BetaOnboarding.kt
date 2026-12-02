package com.lucafilippi.panelpath

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.util.Locale

internal enum class PanelLanguage(val tag: String, val label: String) {
    ENGLISH("en-US", "English (United States)"),
    PORTUGUESE("pt-BR", "Português (Brasil)");

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        fun fromTag(tag: String?) = entries.firstOrNull { it.tag == tag }

        fun suggested(locale: Locale) =
            if (locale.language == "pt") PORTUGUESE else ENGLISH
    }
}

internal class BetaPreferences(context: Context) {
    private val store = context.getSharedPreferences("beta_onboarding", Context.MODE_PRIVATE)

    val language: PanelLanguage?
        get() = PanelLanguage.fromTag(store.getString("language", null))

    val tutorialFinished: Boolean
        get() = store.getBoolean("tutorial_finished", false)

    fun chooseLanguage(language: PanelLanguage) {
        store.edit().putString("language", language.tag).apply()
    }

    fun finishTutorial() {
        store.edit().putBoolean("tutorial_finished", true).apply()
    }
}

internal fun Context.withPanelLanguage(language: PanelLanguage): Context {
    val configuration = Configuration(resources.configuration)
    configuration.setLocale(language.locale)
    return createConfigurationContext(configuration)
}

@Composable
internal fun LanguageWelcome(suggested: PanelLanguage, onConfirm: (PanelLanguage) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(suggested) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Image(painterResource(R.drawable.panelpath_logo), contentDescription = null, Modifier.size(136.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        Text(stringResource(R.string.language_welcome))
        LanguageOptions(selected) { selected = it }
        Button(onClick = { onConfirm(selected) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.continue_action))
        }
    }
}

@Composable
internal fun LanguageOptions(selected: PanelLanguage, onSelect: (PanelLanguage) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        PanelLanguage.entries.forEach { language ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected = language == selected,
                    onClick = { onSelect(language) },
                    role = Role.RadioButton
                ).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RadioButton(selected = language == selected, onClick = null)
                Text(language.label)
            }
        }
    }
}

internal enum class TutorialStep(val route: String, @StringRes val title: Int, @StringRes val detail: Int) {
    WELCOME("home", R.string.tutorial_welcome, R.string.tutorial_welcome_detail),
    NAVIGATION("library", R.string.tutorial_navigation, R.string.tutorial_navigation_detail),
    SEARCH("search", R.string.tutorial_search, R.string.provider_tutorial_search),
    LIBRARY("library", R.string.tutorial_library, R.string.tutorial_library_detail),
    SAGAS("sagas", R.string.tutorial_sagas, R.string.tutorial_sagas_detail),
    DASHBOARD("dashboard", R.string.tutorial_dashboard, R.string.tutorial_dashboard_detail),
    BACKUP("backup", R.string.tutorial_backup, R.string.tutorial_backup_detail),
    COMPLETE("home", R.string.tutorial_complete, R.string.tutorial_complete_detail);

    fun previous() = entries.getOrNull(ordinal - 1)
    fun next() = entries.getOrNull(ordinal + 1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TutorialPanel(step: TutorialStep, onStep: (TutorialStep) -> Unit, onFinish: () -> Unit) {
    BackHandler { step.previous()?.let(onStep) ?: onFinish() }
    Surface(shadowElevation = 8.dp, color = PanelPalette.raised) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.tutorial_progress, step.ordinal + 1, TutorialStep.entries.size),
                style = MaterialTheme.typography.labelMedium, color = PanelPalette.accent)
            LinearProgressIndicator(
                progress = { (step.ordinal + 1f) / TutorialStep.entries.size },
                modifier = Modifier.fillMaxWidth()
            )
            AnimatedContent(step, label = "Tutorial step") { page ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(page.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(page.detail), style = MaterialTheme.typography.bodyMedium)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onFinish) { Text(stringResource(R.string.tutorial_skip)) }
                step.previous()?.let { previous ->
                    OutlinedButton(onClick = { onStep(previous) }) { Text(stringResource(R.string.tutorial_previous)) }
                }
                Button(onClick = { step.next()?.let(onStep) ?: onFinish() }) {
                    Text(stringResource(if (step == TutorialStep.COMPLETE) R.string.tutorial_start else R.string.tutorial_next))
                }
            }
        }
    }
}
