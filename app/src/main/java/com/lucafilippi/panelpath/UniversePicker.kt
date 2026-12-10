package com.lucafilippi.panelpath

import android.app.Application
import androidx.compose.foundation.Image
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
            Modifier.widthIn(max = 740.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp).graphicsLayer { alpha = opacity },
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelLogo(Modifier.size(36.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.choose_universe), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium, color = PanelPalette.ink)
                Text(stringResource(R.string.panelpath_tagline), style = MaterialTheme.typography.bodyMedium,
                    color = PanelPalette.muted)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val enabled = status == StorageStatus.READY
                if (maxWidth >= 560.dp) {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Universe.entries.forEach { UniverseCard(it, enabled, Modifier.weight(1f).fillMaxHeight(), onChoose) }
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
    val shape = RoundedCornerShape(14.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.982f else 1f, tween(140), label = "Universe card press")
    val background = lerp(PanelPalette.background, colors.editorial, if (pressed) 0.68f else 0.38f)
    val outline = lerp(PanelPalette.border, colors.brand, if (pressed) 0.68f else 0.22f)
    val logo = when (universe) {
        Universe.MARVEL -> R.drawable.universe_marvel_logo
        Universe.DC -> R.drawable.universe_dc_logo
    }
    Column(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape)
            .background(background)
            .border(1.dp, outline, shape)
            .clickable(interactionSource = interaction, indication = ripple(), enabled = enabled, role = Role.Button) {
                onChoose(universe)
            }
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Image(painterResource(logo), contentDescription = null,
            modifier = Modifier.size(width = if (universe == Universe.MARVEL) 120.dp else 58.dp, height = 58.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.universe_card_label, universe.label), Modifier.weight(1f),
                color = colors.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null,
                modifier = Modifier.size(20.dp), tint = colors.accent)
        }
    }
}
