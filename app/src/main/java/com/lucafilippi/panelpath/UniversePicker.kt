package com.lucafilippi.panelpath

import android.app.Application
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lucafilippi.panelpath.data.ComicProviderManager
import com.lucafilippi.panelpath.data.Universe
import com.lucafilippi.panelpath.data.UniverseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal enum class StorageStatus { LOADING, READY, FAILED }

internal class UniverseSession(app: Application) : AndroidViewModel(app) {
    val storage = UniverseStorage(app, BuildConfig.VERSION_NAME)
    val catalog = ComicProviderManager(app) {
        val language = BetaPreferences(app).language ?: PanelLanguage.ENGLISH
        app.withPanelLanguage(language).resources
    }
    private val selection = MutableStateFlow<Universe?>(null)
    val active = selection.asStateFlow()
    private val status = MutableStateFlow(StorageStatus.LOADING)
    val storageStatus = status.asStateFlow()
    val reminders = ReadingReminders(app)

    init {
        load()
        viewModelScope.launch {
            selection.collectLatest { universe ->
                if (universe != null) {
                    val dao = storage.database(universe).readings()
                    combine(dao.observeEvents(), dao.observeGoals()) { _, _ -> Unit }.collect {
                        refreshReminders()
                    }
                }
            }
        }
    }

    fun select(universe: Universe) {
        if (status.value == StorageStatus.READY) {
            val changed = reminders.universe != universe
            reminders.select(universe)
            selection.value = universe
            if (changed) viewModelScope.launch { refreshReminders(reset = true) }
        }
    }

    fun remindersChanged() { viewModelScope.launch { refreshReminders() } }

    private suspend fun refreshReminders(reset: Boolean = false) {
        try {
            reminders.refresh(reset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.e("PanelPath", "Could not schedule reading reminders", failure)
        }
    }

    fun initialize() {
        if (status.compareAndSet(StorageStatus.FAILED, StorageStatus.LOADING)) load()
    }

    private fun load() = viewModelScope.launch {
        try {
            storage.initialize()
            status.value = StorageStatus.READY
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.e("PanelPath", "Could not initialize universe storage", failure)
            status.value = StorageStatus.FAILED
        }
    }
}

@Composable
internal fun UniversePicker(status: StorageStatus, onRetry: () -> Unit, onChoose: (Universe) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(320), label = "Universe picker")
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 36.dp).graphicsLayer { alpha = opacity },
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelLogo(Modifier.size(48.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(R.string.choose_universe), style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.panelpath_tagline), color = PanelPalette.muted)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val enabled = status == StorageStatus.READY
                if (maxWidth >= 600.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Universe.entries.forEach { UniverseCard(it, enabled, Modifier.weight(1f), onChoose) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Universe.entries.forEach { UniverseCard(it, enabled, Modifier.fillMaxWidth(), onChoose) }
                    }
                }
            }
            when (status) {
                StorageStatus.LOADING -> LinearProgressIndicator(Modifier.fillMaxWidth())
                StorageStatus.FAILED -> {
                    Text(stringResource(R.string.universe_load_failed), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.universe_retry)) }
                }
                StorageStatus.READY -> Unit
            }
        }
    }
}

@Composable
private fun UniverseCard(universe: Universe, enabled: Boolean, modifier: Modifier, onChoose: (Universe) -> Unit) {
    val colors = colorsFor(universe)
    val shape = PanelShape.feature
    Column(
        modifier.clip(shape)
            .background(Brush.linearGradient(listOf(colors.editorial, colors.background)))
            .border(1.dp, colors.brand, shape)
            .clickable(enabled = enabled, role = Role.Button) { onChoose(universe) }
            .heightIn(min = 138.dp).padding(horizontal = 24.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.width(38.dp).height(4.dp).clip(PanelShape.control).background(colors.brand))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.universe_card_label, universe.label), color = Color.White,
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
    }
}
