package com.lucafilippi.panelpath

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.res.Resources
import android.os.Bundle
import androidx.room.withTransaction
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import coil.compose.AsyncImage
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class MainActivity : ComponentActivity() {
    private lateinit var universeSession: UniverseSession
    private var reminderDestination by mutableStateOf<Universe?>(null)

    private fun acceptReminder(intent: Intent) {
        if (intent.action != ReadingReminders.OPEN) return
        reminderDestination = Universe.entries.find { it.name == intent.getStringExtra(ReadingReminders.EXTRA_UNIVERSE) }
        intent.action = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptReminder(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("reminderDestination", reminderDestination?.name)
    }

    override fun onResume() {
        super.onResume()
        universeSession.remindersChanged()
    }

    override fun attachBaseContext(newBase: Context) {
        val language = BetaPreferences(newBase).language
            ?: PanelLanguage.suggested(Resources.getSystem().configuration.locales[0])
        super.attachBaseContext(newBase.withPanelLanguage(language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val beta = BetaPreferences(this)
        val currentLanguage = beta.language
        fun selectLanguage(language: PanelLanguage) {
            if (language != currentLanguage) {
                beta.chooseLanguage(language)
                recreate()
            }
        }
        val session = ViewModelProvider(this)[UniverseSession::class.java]
        universeSession = session
        reminderDestination = Universe.entries.find { it.name == savedInstanceState?.getString("reminderDestination") }
        acceptReminder(intent)
        setContent {
            val active by session.active.collectAsStateWithLifecycle()
            val storageStatus by session.storageStatus.collectAsStateWithLifecycle()
            val state = rememberSaveableStateHolder()
            var showSplash by rememberSaveable { mutableStateOf(savedInstanceState == null) }
            LaunchedEffect(reminderDestination, storageStatus, currentLanguage) {
                val requested = reminderDestination
                if (requested != null && currentLanguage != null && storageStatus == StorageStatus.READY)
                    session.select(requested)
            }
            LaunchedEffect(showSplash) {
                if (showSplash) {
                    delay(3000L)
                    showSplash = false
                }
            }
            PanelTheme(active) {
                Surface(color = PanelPalette.background, modifier = Modifier.fillMaxSize()) {
                    when {
                        showSplash -> PanelBrandSplash(active)
                        currentLanguage == null ->
                            LanguageWelcome(PanelLanguage.suggested(resources.configuration.locales[0]), ::selectLanguage)
                        active == null || storageStatus != StorageStatus.READY ->
                            UniversePicker(storageStatus, session::initialize, session::select)
                        else -> {
                            val universe = checkNotNull(active)
                            state.SaveableStateProvider(universe.name) {
                                val vm: PanelViewModel = viewModel(
                                    key = universe.name,
                                    factory = viewModelFactory { initializer {
                                        PanelViewModel(application, universe, session.storage, session.catalog)
                                    } }
                                )
                                PanelPathApp(beta, currentLanguage, ::selectLanguage, vm, session,
                                    openReminder = reminderDestination == universe,
                                    onReminderOpened = { reminderDestination = null })
                            }
                        }
                    }
                }
            }
        }
    }
}

enum class MembershipMode { ALL, SELECTED, RANGE }

internal class PanelViewModel(
    app: Application,
    val universe: Universe,
    private val storage: UniverseStorage,
    private val catalog: ComicProviderManager
) : AndroidViewModel(app) {
    private fun uiResources(): Resources {
        val context = getApplication<Application>()
        val language = BetaPreferences(context).language ?: PanelLanguage.ENGLISH
        return context.withPanelLanguage(language).resources
    }
    private val appDb = storage.database(universe)
    private val preferences = AppPreferences(app, storage.database(Universe.MARVEL))
    val libraryPreferences = preferences.values.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BackupPreferences())
    val backupFiles = BackupFiles(app, storage, universe)
    val folderStore = storage.folders
    val folderIndex = folderStore.index.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val folderLibrary = folderStore.library.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun folderAction(success: Int, action: suspend () -> Unit) = viewModelScope.launch {
        try {
            action()
            message.value = uiResources().getString(success)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            message.value = uiResources().getString(R.string.folder_error)
        }
    }
    fun updateLibraryPreferences(transform: (BackupPreferences) -> BackupPreferences) = viewModelScope.launch { preferences.update(transform) }
    suspend fun initializeBackupPreferences() = preferences.initialize()
    val metadataProgress = MutableStateFlow<MetadataProgress?>(null)
    private val library = LibraryRepository(appDb.issues(), appDb)
    private val sagaRepo = SagaRepository(appDb)
    private val readingLog = ReadingLogRepository(appDb)
    suspend fun ongoingReading() = appDb.readings().ongoingReading()
    val readingEvents = readingLog.events.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val globalEvents = storage.reading.events.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val historyIssues = storage.reading.historyIssues.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val goalState = storage.reading.goals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GlobalGoals(emptyList(), emptySet()))
    fun chooseGoals(state: GlobalGoals, keep: Set<GoalChoice>) = viewModelScope.launch {
        storage.chooseGoals(state, keep)
    }
    fun recordReadings(issueIds: List<String>, date: java.time.LocalDate, time: java.time.LocalTime?, requestId: String,
        completedNow: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        try {
            appDb.withTransaction {
                issueIds.distinct().forEach { readingLog.record(it, date, time, "$requestId:$it", completedNow = completedNow) }
            }
        } catch (e: IllegalArgumentException) { message.value = readingError(e) }
        finally { onDone() }
    }
    fun recordReading(issueId: String, date: java.time.LocalDate, time: java.time.LocalTime?, requestId: String, onDone: () -> Unit) = viewModelScope.launch {
        try { readingLog.record(issueId, date, time, requestId); onDone() } catch (e: IllegalArgumentException) { message.value = readingError(e) }
    }
    fun editReading(id: String, date: java.time.LocalDate, time: java.time.LocalTime?, onDone: () -> Unit) = viewModelScope.launch {
        try { storage.reading.edit(id, date, time) } catch (e: IllegalArgumentException) { message.value = readingError(e) } finally { onDone() }
    }
    fun deleteReading(id: String) = viewModelScope.launch { storage.reading.delete(id) }
    fun saveReadingGoal(goal: ReadingGoal, onDone: () -> Unit = {}) = viewModelScope.launch {
        try { storage.reading.saveGoal(goal); onDone() } catch (e: IllegalArgumentException) { message.value = uiResources().getString(R.string.goal_validation_error) }
    }
    private fun readingError(error: IllegalArgumentException) = uiResources().getString(when (error.message) {
        "A leitura nÃƒÂ£o pode estar no futuro." -> R.string.future_reading_error
        "Quadrinho nÃƒÂ£o encontrado." -> R.string.missing_reading_issue_error
        else -> R.string.reading_validation_error
    })

    fun deleteReadingGoal(id: String) = viewModelScope.launch { storage.reading.deleteGoal(id) }
    internal val providerPreferences = catalog.preferences
    internal val providerConnections = catalog.connections
    private val metadataRepair = MetadataRepair(appDb, { catalog.seriesDetail(it, universe) }, { catalog.issue(it, universe) })
    val profile = preferences.values.map { value ->
        value.profileId?.let { LocalProfile(it, value.profileName.orEmpty(), value.profileCreated ?: 0) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val allIssues = library.issues.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val issues = allIssues.map { rows ->
        if (rows.none { it.collectionOnly }) rows else rows.filterNot { it.collectionOnly }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun togglePhysical(issue: SavedIssue) = viewModelScope.launch { library.togglePhysicalCollection(issue.id) }
    fun togglePhysical(issue: CatalogIssue) = viewModelScope.launch { library.togglePhysicalCollection(issue) }
    val savedSeries = sagaRepo.series.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sagas = sagaRepo.sagas.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sagaEntries = sagaRepo.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trackedIssues = sagaRepo.tracked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val busy = MutableStateFlow(false)
    val searchBusy = MutableStateFlow(false)
    val seriesBusy = MutableStateFlow(false)
    val issueBusy = MutableStateFlow(false)
    val seriesFailure = MutableStateFlow<String?>(null)
    val issueFailure = MutableStateFlow<String?>(null)
    val searchNotice = MutableStateFlow<String?>(null)
    val searchTerm = MutableStateFlow("")
    internal val searchProvider = MutableStateFlow<ComicProvider?>(null)
    val message = MutableStateFlow<String?>(null)
    val searchResults = MutableStateFlow<List<CatalogSeries>>(emptyList())
    val searchHasNext = MutableStateFlow(false)
    val issueSearchResults = MutableStateFlow<List<CatalogIssue>>(emptyList())
    val issueSearchHasNext = MutableStateFlow(false)
    val seriesIssues = MutableStateFlow<List<CatalogIssue>>(emptyList())
    val issuesHasNext = MutableStateFlow(false)
    val selectedIssue = MutableStateFlow<CatalogIssue?>(null)
    val selectedSeries = MutableStateFlow<CatalogSeries?>(null)
    val importProgress = MutableStateFlow<String?>(null)
    private var importJob: Job? = null
    private var searchJob: Job? = null
    private var searchEpoch = 0
    private var seriesJob: Job? = null
    private var issueJob: Job? = null
    private var issueEpoch = 0
    private var seriesProvider: ComicProvider? = null
    private var issuesProvider: ComicProvider? = null
    private var searchPage = 0
    private var issueSearchPage = 0
    private var seriesId = 0
    private var issuePage = 0

    init { if (catalog.hasLegacyMetronToken()) repairMetadata(false) }

    fun repairMetadata(manual: Boolean = true) = viewModelScope.launch {
        try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            metadataRepair.run(manual, canFetch = { key ->
                ComicProvider.fromKey(key)?.let { provider ->
                    if (manual) catalog.available(provider) else providerConnections.value[provider]?.configured == true
                } == true
            }) { metadataProgress.value = it }
        } } catch (ex: kotlinx.coroutines.CancellationException) { throw ex }
        catch (_: Exception) {
            metadataProgress.value = (metadataProgress.value ?: MetadataProgress(0, 0, 0, 0, false))
                .copy(running = false, warning = uiResources().getString(R.string.ui_metadata_repair_could_not_finish_try_again_later))
        }
    }

    fun clearMessage() { message.value = null }
    fun createProfile(name: String, onDone: () -> Unit) = viewModelScope.launch { if (name.isBlank()) { message.value = uiResources().getString(R.string.ui_enter_a_profile_name); return@launch }; preferences.create(name.trim()); onDone() }
    fun rename(name: String) = viewModelScope.launch { if (name.isNotBlank()) preferences.update { it.copy(profileName = name.trim()) } }
    internal fun hasLegacyMetronToken() = catalog.hasLegacyMetronToken()

    internal fun changeProviderPreferences(value: ProviderPreferences) {
        catalog.setPreferences(value)
        if (searchProvider.value == null && searchTerm.value.isNotBlank()) search(searchTerm.value)
    }

    internal fun removeCredentials(provider: ComicProvider) {
        catalog.remove(provider)
    }

    internal fun testProvider(provider: ComicProvider, login: ProviderLogin? = null,
        onResult: (String?) -> Unit = {}) = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        try {
            when (val result = catalog.test(provider, login)) {
                is ApiResult.Success -> {
                    message.value = uiResources().getString(R.string.provider_connected_message, provider.label)
                    onResult(null)
                    if (login != null && provider == ComicProvider.METRON) repairMetadata(false)
                }
                is ApiResult.Failure -> {
                    if (login == null) message.value = result.message
                    onResult(result.message)
                }
            }
        } catch (_: java.security.GeneralSecurityException) {
            val error = uiResources().getString(R.string.provider_save_error)
            message.value = error
            onResult(error)
        } finally {
            busy.value = false
        }
    }

    fun addManual(title: String, series: String, number: String, year: String, status: ReadingStatus, onDone: () -> Unit) = viewModelScope.launch {
        if (title.isBlank()) { message.value = uiResources().getString(R.string.ui_comic_title_is_required); return@launch }
        library.add(SavedIssue(title = title.trim(), series = series.trim(), number = number.trim(), year = year.toIntOrNull(), status = status, completedAt = if (status == ReadingStatus.COMPLETED) System.currentTimeMillis() else null), completedNow = true)
        onDone()
    }
    var undoAction: (() -> Unit)? = null
    fun bulkAction(selected: List<SavedIssue>, action: String) = viewModelScope.launch {
        val undo = readingLog.applyIssueAction(selected.map { it.id }, action)
        undoAction = { viewModelScope.launch { readingLog.undo(undo) } }
        message.value = if ((action == "Unread" || action == "Reading") && undo.any { it.after.status == ReadingStatus.COMPLETED })
            uiResources().getString(R.string.ui_your_manual_reading_records_were_kept_edit_or_delete_them_in)
        else uiResources().getString(R.string.ui_issues_updated, undo.size, bulkActionLabel(action, uiResources()))
    }
    fun setStatus(issue: SavedIssue, status: ReadingStatus) { bulkAction(listOf(issue), if (status == ReadingStatus.COMPLETED) "Read" else if (status == ReadingStatus.WANT_TO_READ) "Unread" else "Reading") }

    fun rate(issue: SavedIssue, category: RatingCategory, rating: Int?) = viewModelScope.launch {
        library.setRating(issue, rating, category)
    }
    fun rateRemote(issue: CatalogIssue, category: RatingCategory, rating: Int?) = viewModelScope.launch {
        library.setRating(library.ensureRemote(issue), rating, category)
    }
    fun setRemoteStatus(issue: CatalogIssue, status: ReadingStatus) = viewModelScope.launch {
        val canonical = library.ensureRemote(issue); library.setStatus(canonical, status); sagaRepo.recordIssueActivity(canonical.id)
    }
    fun remove(issue: SavedIssue, onDone: () -> Unit) = viewModelScope.launch {
        folderStore.release(FolderTarget(universe, FolderKind.ISSUE, issue.id)) { library.remove(issue) }
        onDone()
    }
    fun saveLocalIssue(issue: SavedIssue) = viewModelScope.launch { library.save(issue) }
    fun prepareReading(issue: CatalogIssue, onReady: (SavedIssue) -> Unit) = viewModelScope.launch { onReady(library.ensureRemote(issue)) }
    fun queueRemote(issue: CatalogIssue) = viewModelScope.launch { library.queue(library.ensureRemote(issue)) }
    fun queueIssue(issue: SavedIssue) = viewModelScope.launch { library.queue(issue) }
    fun unqueueIssue(issue: SavedIssue) { bulkAction(listOf(issue), "Remove") }
    fun reorderQueue(issues: List<SavedIssue>) = viewModelScope.launch { library.reorderQueue(issues.map { it.id }) }
    fun favoriteIn(home: Universe, series: SavedSeries) = viewModelScope.launch {
        storage.database(home).sagas().setFavorite(series.metronId, !series.favorite)
    }
    fun favoriteSeries(metronId: Int, favorite: Boolean) = viewModelScope.launch { appDb.sagas().setFavorite(metronId, favorite) }
    internal fun chooseSearchProvider(provider: ComicProvider?) {
        searchProvider.value = provider
        search(searchTerm.value)
    }

    fun search(text: String) {
        searchTerm.value = text
        val epoch = ++searchEpoch
        searchJob?.cancel()
        searchResults.value = emptyList()
        issueSearchResults.value = emptyList()
        searchHasNext.value = false
        issueSearchHasNext.value = false
        searchPage = 0
        issueSearchPage = 0
        seriesProvider = null
        issuesProvider = null
        searchNotice.value = null
        searchBusy.value = text.isNotBlank()
        if (text.isBlank()) return
        searchJob = viewModelScope.launch {
            try {
                delay(400)
                performSearch(epoch, forIssues = false)
                performSearch(epoch, forIssues = true)
            } finally {
                if (epoch == searchEpoch) searchBusy.value = false
            }
        }
    }

    fun loadMoreSeries() = loadSearchPage(forIssues = false)
    fun loadMoreSearchIssues() = loadSearchPage(forIssues = true)

    private fun loadSearchPage(forIssues: Boolean) {
        if (searchBusy.value || searchTerm.value.isBlank()) return
        val epoch = searchEpoch
        searchBusy.value = true
        searchJob = viewModelScope.launch {
            try { performSearch(epoch, forIssues) }
            finally { if (epoch == searchEpoch) searchBusy.value = false }
        }
    }

    private suspend fun performSearch(epoch: Int, forIssues: Boolean) {
        val query = searchTerm.value.trim()
        val selection = searchProvider.value
        if (forIssues) {
            val outcome = catalog.searchIssues(query, issueSearchPage + 1, selection, issuesProvider, universe)
            if (epoch != searchEpoch) return
            when (val result = outcome.result) {
                is ApiResult.Success -> {
                    issuesProvider = outcome.provider
                    issueSearchPage++
                    issueSearchResults.value = (issueSearchResults.value + result.value.results).distinctBy { it.id }
                    issueSearchHasNext.value = result.value.next != null
                    showSearchSource(outcome)
                }
                is ApiResult.Failure -> if (searchPage == 0 || selection != null) {
                    searchNotice.value = if (selection == null && searchPage == 0) {
                        uiResources().getString(R.string.provider_no_available)
                    } else result.message
                }
            }
        } else {
            val outcome = catalog.searchSeries(query, searchPage + 1, selection, seriesProvider, universe)
            if (epoch != searchEpoch) return
            when (val result = outcome.result) {
                is ApiResult.Success -> {
                    seriesProvider = outcome.provider
                    searchPage++
                    searchResults.value = (searchResults.value + result.value.results).distinctBy { it.id }
                    searchHasNext.value = result.value.next != null
                    showSearchSource(outcome)
                }
                is ApiResult.Failure -> searchNotice.value = result.message
            }
        }
    }

    private fun showSearchSource(outcome: CatalogSearchResult<*>) {
        val provider = outcome.provider ?: return
        val previous = outcome.switchedFrom ?: return
        searchNotice.value = uiResources().getString(
            if (outcome.switchReason == ProviderError.RATE_LIMIT) R.string.provider_rate_fallback_notice
            else R.string.provider_fallback_notice, previous.label, provider.label
        )
    }

    fun openSeries(id: Int) {
        seriesJob?.cancel()
        seriesId = id
        issuePage = 0
        seriesIssues.value = emptyList()
        issuesHasNext.value = false
        selectedSeries.value = null
        seriesFailure.value = null
        seriesBusy.value = true
        seriesJob = viewModelScope.launch {
            try {
                when (val result = catalog.seriesDetail(id, universe)) {
                    is ApiResult.Success -> {
                        selectedSeries.value = result.value
                        sagaRepo.fillSeriesMetadata(result.value)
                        fetchIssuePage(id)
                    }
                    is ApiResult.Failure -> seriesFailure.value = result.message
                }
            } finally {
                if (id == seriesId) seriesBusy.value = false
            }
        }
    }

    fun loadMoreIssues() {
        if (seriesBusy.value || !issuesHasNext.value) return
        val id = seriesId
        seriesFailure.value = null
        seriesBusy.value = true
        seriesJob = viewModelScope.launch {
            try { fetchIssuePage(id) }
            finally { if (id == seriesId) seriesBusy.value = false }
        }
    }

    private suspend fun fetchIssuePage(id: Int) {
        when (val result = catalog.issues(id, issuePage + 1, universe)) {
            is ApiResult.Success -> {
                currentCoroutineContext().ensureActive()
                val previousSize = seriesIssues.value.size
                issuePage++
                seriesIssues.value = (seriesIssues.value + result.value.results).distinctBy { it.id }
                issuesHasNext.value = result.value.next != null && seriesIssues.value.size > previousSize
                sagaRepo.fillSeriesCover(id, result.value.results.firstOrNull()?.image)
                library.refreshSavedIssues(result.value.results)
            }
            is ApiResult.Failure -> seriesFailure.value = result.message
        }
    }

    fun openIssue(id: Int) {
        val epoch = ++issueEpoch
        issueJob?.cancel()
        selectedIssue.value = null
        issueFailure.value = null
        issueJob = viewModelScope.launch {
            issueBusy.value = true
            try {
                when (val result = catalog.issue(id, universe)) {
                    is ApiResult.Success -> selectedIssue.value = result.value
                    is ApiResult.Failure -> issueFailure.value = result.message
                }
            } finally { if (epoch == issueEpoch) issueBusy.value = false }
        }
    }

    fun saveCatalogIssue(issue: CatalogIssue, onDone: () -> Unit) = viewModelScope.launch {
        val details = if (ComicProvider.fromKey(issue.id) == ComicProvider.GCD && issue.coverDate == null) {
            (catalog.issue(issue.id, universe) as? ApiResult.Success)?.value ?: issue
        } else issue
        val duplicate = issues.value.any { !it.matchesCatalogId(details.id) && it.looksLike(details) }
        val saved = library.ensureRemote(details, true)
        message.value = uiResources().getString(if (duplicate && saved.metronId == details.id)
            R.string.provider_possible_duplicate else R.string.ui_issue_saved_to_your_library)
        onDone()
    }
    fun saveSeries(dto: CatalogSeries, cover: String? = null) = viewModelScope.launch {
        sagaRepo.saveSeries(dto, cover ?: seriesIssues.value.firstOrNull()?.image)
        if (ComicProvider.fromKey(dto.id) == ComicProvider.METRON && (dto.series.validTitle() == null || dto.volume == null)) repairMetadata(false)
        message.value = uiResources().getString(R.string.ui_series_saved_to_your_library)
    }
    fun removeSeries(series: SavedSeries, onDone: () -> Unit) = viewModelScope.launch {
        folderStore.release(FolderTarget(universe, FolderKind.SERIES, series.id)) { sagaRepo.removeSeries(series) }
        onDone()
    }
    fun createSaga(name: String, description: String, onDone: (String) -> Unit) = viewModelScope.launch {
        if (name.isBlank()) { message.value = uiResources().getString(R.string.ui_saga_name_is_required); return@launch }
        onDone(sagaRepo.createSaga(name, description).id)
    }
    fun renameSaga(saga: Saga, name: String, description: String, onDone: () -> Unit) = viewModelScope.launch {
        if (name.isBlank()) { message.value = uiResources().getString(R.string.ui_saga_name_is_required); return@launch }
        sagaRepo.renameSaga(saga, name, description); onDone()
    }
    fun deleteSaga(saga: Saga, onDone: () -> Unit) = viewModelScope.launch { sagaRepo.deleteSaga(saga); onDone() }
    fun setSagaCover(saga: Saga, cover: String?) = viewModelScope.launch { sagaRepo.setCover(saga, cover) }
    fun addIssueToSaga(sagaId: String, issue: SavedIssue, onDone: () -> Unit = {}) = viewModelScope.launch {
        if (sagaRepo.addIssue(sagaId, issue)) { message.value = uiResources().getString(R.string.ui_issue_added_to_saga); onDone() }
        else message.value = uiResources().getString(R.string.ui_this_issue_is_already_in_that_saga)
    }
    fun addRemoteIssueToSaga(sagaId: String, issue: CatalogIssue, onDone: () -> Unit = {}) = viewModelScope.launch {
        if (sagaRepo.addRemoteIssue(sagaId, issue)) { message.value = uiResources().getString(R.string.ui_issue_added_to_saga); onDone() }
        else message.value = uiResources().getString(R.string.ui_this_issue_is_already_in_that_saga)
    }
    fun addSeriesToSaga(sagaId: String, dto: CatalogSeries, mode: MembershipMode,
                        selected: List<CatalogIssue>, rangeStart: Int?, rangeEnd: Int?, onDone: () -> Unit) {
        importJob?.cancel()
        importJob = viewModelScope.launch {
            importProgress.value = uiResources().getString(R.string.ui_preparing_issues)
            try {
                val chosen = if (mode != MembershipMode.SELECTED) {
                    val gathered = mutableListOf<CatalogIssue>()
                    var page = 1
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        when (val result = catalog.issues(dto.id, page, universe)) {
                            is ApiResult.Failure -> { message.value = uiResources().getString(R.string.ui_saga_import_stopped, result.message); return@launch }
                            is ApiResult.Success -> {
                                gathered += result.value.results
                                importProgress.value = uiResources().getString(R.string.ui_loaded_issues, gathered.size, dto.issueCount?.let { " / $it" }.orEmpty())
                                if (result.value.next == null) break
                                page++
                                if (page > 1000) { message.value = uiResources().getString(R.string.ui_series_is_too_large_to_import_safely); return@launch }
                            }
                        }
                    }
                    if (mode == MembershipMode.RANGE) {
                        val start = rangeStart ?: return@launch
                        val end = rangeEnd ?: return@launch
                        gathered.filter { it.number?.toIntOrNull()?.let { number -> number in start..end } == true }
                    } else gathered
                } else selected
                if (chosen.isEmpty()) { message.value = uiResources().getString(R.string.ui_select_at_least_one_issue); return@launch }
                sagaRepo.addSeries(sagaId, dto, chosen)
                message.value = uiResources().getString(R.string.ui_series_added_to_saga_with_issues, chosen.size)
                onDone()
            } catch (_: CancellationException) { message.value = uiResources().getString(R.string.ui_saga_import_cancelled_no_membership_was_changed) }
            finally { importProgress.value = null }
        }
    }
    fun cancelImport() { importJob?.cancel() }
    fun moveSagaEntry(entry: SagaEntry, direction: Int) = viewModelScope.launch { sagaRepo.moveEntry(entry, direction) }
    fun moveTracked(item: SagaTrackedIssue, direction: Int) = viewModelScope.launch { sagaRepo.moveTracked(item, direction) }
    fun removeSagaEntry(entry: SagaEntry) = viewModelScope.launch { sagaRepo.removeEntry(entry) }
    fun openSaga(sagaId: String) = viewModelScope.launch { sagaRepo.openSaga(sagaId) }
}

@Composable private fun PanelPathApp(
    beta: BetaPreferences,
    language: PanelLanguage,
    onLanguage: (PanelLanguage) -> Unit,
    vm: PanelViewModel,
    session: UniverseSession,
    openReminder: Boolean,
    onReminderOpened: () -> Unit
) {
    val strings = LocalContext.current.resources
    val goalState by vm.goalState.collectAsStateWithLifecycle()
    if (goalState.conflicts.isNotEmpty()) GoalConflictDialog(vm, goalState)
    val profile by vm.profile.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val updateVm: UpdateViewModel = viewModel()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route.orEmpty()
    var tutorial by rememberSaveable {
        mutableStateOf(if (beta.tutorialFinished) null else TutorialStep.WELCOME)
    }
    val step = tutorial
    LaunchedEffect(openReminder, backStack != null) {
        if (openReminder && backStack != null) {
            val issue = vm.ongoingReading()
            tutorial = null
            nav.navigate(issue?.let { "saved/${Uri.encode(it)}" } ?: "dashboard") {
                popUpTo("home")
                launchSingleTop = true
            }
            onReminderOpened()
        }
    }
    LaunchedEffect(step, backStack != null) {
        if (step != null && backStack != null && route.substringBefore('?') != step.route) {
            nav.navigate(step.route) { popUpTo("home"); launchSingleTop = true }
        }
    }
    fun finishTutorial() {
        beta.finishTutorial()
        tutorial = null
        nav.popBackStack("home", inclusive = false)
    }
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val owner = checkNotNull(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current)
    fun openFolder(id: String?) { nav.navigate(if (id == null) "unorganized" else "folder/${Uri.encode(id)}") }
    fun openMember(item: FolderItem) {
        val home = item.target.universe.name
        val series = item.series
        if (series != null) nav.navigate("folder-series/$home/${series.metronId}")
        else nav.navigate("folder-issue/$home/${Uri.encode(item.target.itemId)}")
    }
    // Resolve against the owning database without switching the user's active library.
    @Composable fun MemberScreen(home: Universe, content: @Composable (PanelViewModel) -> Unit) {
        val memberVm = if (home == vm.universe) vm else viewModel<PanelViewModel>(
            viewModelStoreOwner = owner, key = home.name, factory = viewModelFactory {
                initializer { PanelViewModel(vm.getApplication(), home, session.storage, session.catalog) }
            })
        if (memberVm !== vm) {
            val notice by memberVm.message.collectAsStateWithLifecycle()
            LaunchedEffect(notice) {
                notice?.let { snackbar.showSnackbar(it); memberVm.clearMessage() }
            }
        }
        PanelTheme(home) { content(memberVm) }
    }
    LaunchedEffect(message) { message?.let { val undo = vm.undoAction; vm.undoAction = null; if (snackbar.showSnackbar(it, actionLabel = if (undo != null) strings.getString(R.string.ui_undo) else null) == SnackbarResult.ActionPerformed) undo?.invoke(); vm.clearMessage() } }
    Scaffold(containerColor = PanelPalette.background, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if ((profile != null || step != null) && (route == "home" || route == "library" || route == "queue" || route == "sagas" || route == "ratings" || route == "dashboard" || route.startsWith("search"))) {
            val destinations = listOf(
                Triple("library", strings.getString(R.string.ui_library), Icons.Outlined.Book),
                Triple("sagas", strings.getString(R.string.ui_sagas), Icons.Outlined.Layers),
                Triple("ratings", strings.getString(R.string.ui_ratings), Icons.Outlined.StarBorder),
                Triple("dashboard", strings.getString(R.string.ui_dashboard), Icons.Outlined.BarChart),
                Triple("search", strings.getString(R.string.ui_search), Icons.Outlined.Search)
            )
            val selectedDestination = when {
                route == "home" -> "library"
                route.startsWith("search") -> "search"
                else -> route
            }
            val scale = LocalDensity.current.fontScale
            val compactLabels = scale >= 1.6f
            val labelStyle = MaterialTheme.typography.labelSmall
            // Keep long labels together in the five equal tabs on small screens.
            val tabWidth = LocalConfiguration.current.screenWidthDp / destinations.size
            val labelWidth = ((tabWidth - 2) / (58f * scale)).coerceIn(.72f, 1f)
            val tabStyle = if (labelWidth == 1f) labelStyle else labelStyle.copy(
                textGeometricTransform = TextGeometricTransform(scaleX = labelWidth)
            )
            Column(Modifier.background(PanelPalette.surface)) {
                HorizontalDivider(color = PanelPalette.border)
                if (compactLabels) {
                    destinations.find { it.first == selectedDestination }?.let { (_, label) ->
                        Text(label, Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)
                            .clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium, color = PanelPalette.ink)
                    }
                }
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )).selectableGroup().padding(vertical = 4.dp)) {
                    destinations.forEach { (destination, label, icon) ->
                        val selected = destination == selectedDestination
                        Column(
                            Modifier.weight(1f).heightIn(min = 52.dp).clip(PanelShape.control)
                                .selectable(selected = selected, enabled = step == null, role = Role.Tab) {
                                    nav.navigate(destination) { popUpTo("home"); launchSingleTop = true; restoreState = true }
                                }.semantics { if (compactLabels) contentDescription = label }
                                .padding(horizontal = 1.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = if (compactLabels) Arrangement.Center else Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                Modifier.size(48.dp, 28.dp).clip(PanelShape.control)
                                    .background(if (selected) PanelPalette.editorial else Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = null, tint = if (selected) PanelPalette.accent else PanelPalette.muted, modifier = Modifier.size(22.dp))
                            }
                            if (!compactLabels) {
                                Text(label, color = if (selected) PanelPalette.ink else PanelPalette.muted,
                                    style = tabStyle, textAlign = TextAlign.Center,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            Box(Modifier.weight(1f)) {
                NavHost(
                    navController = nav,
                    startDestination = "home",
                    modifier = Modifier.fillMaxSize().then(
                        if (step == null) Modifier else Modifier.clearAndSetSemantics {}
                    ),
                    enterTransition = { fadeIn(tween(170)) },
                    exitTransition = { fadeOut(tween(120)) }
                ) {
                    composable("home") { if (profile == null) WelcomeScreen(vm, { nav.navigate("backup") }, { provider ->
                        nav.navigate("providers?edit=${provider.name}")
                    }) { nav.navigate("library") } else LibraryV2Screen(vm, { nav.navigate("manual") }, { nav.navigate("saved/$it") }, { nav.navigate("series/$it") }, { nav.navigate("saga/$it") }, { nav.navigate("settings") }, { nav.navigate("queue") }, { nav.navigate("history") }, ::openFolder) }
                    composable("library") { LibraryV2Screen(vm, { nav.navigate("manual") }, { nav.navigate("saved/$it") }, { nav.navigate("series/$it") }, { nav.navigate("saga/$it") }, { nav.navigate("settings") }, { nav.navigate("queue") }, { nav.navigate("history") }, ::openFolder) }
                    composable("unorganized") {
                        FolderContents(vm, null, false, { nav.popBackStack() }, {}, ::openMember)
                    }
                    composable("folder/{id}") { entry ->
                        val id = requireNotNull(entry.arguments?.getString("id"))
                        FolderContents(vm, id, false, { nav.popBackStack() },
                            { nav.navigate("folder-add/${Uri.encode(id)}") }, ::openMember)
                    }
                    composable("folder-add/{id}") { entry ->
                        FolderContents(vm, requireNotNull(entry.arguments?.getString("id")), true,
                            { nav.popBackStack() }, {}, {})
                    }
                    composable("folder-issue/{home}/{id}") { entry ->
                        val args = requireNotNull(entry.arguments)
                        MemberScreen(Universe.valueOf(requireNotNull(args.getString("home")))) { local ->
                            SavedDetailsV2Screen(local, requireNotNull(args.getString("id"))) { nav.popBackStack() }
                        }
                    }
                    composable("folder-series/{home}/{id}") { entry ->
                        val args = requireNotNull(entry.arguments)
                        val home = requireNotNull(args.getString("home"))
                        MemberScreen(Universe.valueOf(home)) { local ->
                            SeriesV2Screen(local, requireNotNull(args.getString("id")).toInt(), "",
                                { nav.navigate("folder-catalog/$home/$it") },
                                { nav.navigate("folder-issue/$home/${Uri.encode(it)}") })
                        }
                    }
                    composable("folder-catalog/{home}/{id}") { entry ->
                        val args = requireNotNull(entry.arguments)
                        MemberScreen(Universe.valueOf(requireNotNull(args.getString("home")))) { local ->
                            RemoteIssueV2Screen(local, requireNotNull(args.getString("id")).toInt(), "") { nav.popBackStack() }
                        }
                    }
                    composable("queue") { ReadingQueueScreen(vm, { nav.navigate("saved/$it") }, { nav.navigate("settings") }) }
                    composable("history") { ReadingHistoryScreen(vm, { nav.navigate("saved/$it") }, { nav.navigate("settings") }) }
                    composable("manual") { ManualScreen(vm) { nav.popBackStack() } }
                    composable("saved/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { SavedDetailsV2Screen(vm, it.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
                    composable("search?target={target}", arguments = listOf(navArgument("target") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        val target = entry.arguments?.getString("target").orEmpty()
                        SearchV2Screen(vm, { nav.navigate("series/$it?target=$target") }, { nav.navigate("issue/$it?target=$target") }, { nav.navigate("settings") }, { nav.navigate("providers") })
                    }
                    composable("series/{id}?target={target}", arguments = listOf(navArgument("id") { type = NavType.IntType }, navArgument("target") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        val target = entry.arguments?.getString("target").orEmpty()
                        SeriesV2Screen(vm, entry.arguments!!.getInt("id"), target, { id -> nav.navigate("issue/$id?target=$target") }, { nav.navigate("saved/$it") })
                    }
                    composable("issue/{id}?target={target}", arguments = listOf(navArgument("id") { type = NavType.IntType }, navArgument("target") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        RemoteIssueV2Screen(vm, entry.arguments!!.getInt("id"), entry.arguments?.getString("target").orEmpty()) { nav.navigate("library") }
                    }
                    composable("sagas") { SagasScreen(vm, { nav.navigate("saga-create") }, { nav.navigate("saga/$it") }, { nav.navigate("settings") }) }
                    composable("saga-create") { SagaEditScreen(vm, null, { nav.popBackStack() }, { id -> nav.navigate("saga/$id") { popUpTo("sagas") } }) }
                    composable("saga-edit/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { SagaEditScreen(vm, it.arguments?.getString("id"), { nav.popBackStack() }, { nav.popBackStack() }) }
                    composable("saga/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        SagaDetailScreen(vm, id, { nav.navigate("saga-add/$id") }, { nav.navigate("saga-edit/$id") }, { nav.navigate("saved/$it") }, { nav.navigate("series/$it?target=$id") }, { nav.popBackStack() })
                    }
                    composable("saga-add/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        SagaAddScreen(vm, id, { nav.navigate("search?target=$id") }, { nav.navigate("series/$it?target=$id") }, { nav.popBackStack() })
                    }
                    composable("ratings") { SeriesRatingsScreen(vm, { nav.navigate("saved/$it") }, { nav.navigate("settings") }) }
                    composable("dashboard") { DashboardScreen(vm, { nav.navigate("series/$it") }, { nav.navigate("saved/$it") }, { nav.navigate("settings") }) }
                    composable("backup") { BackupScreen(vm) { nav.popBackStack() } }
                    composable("updates") { UpdatesScreen(updateVm) { nav.popBackStack() } }
                    composable("notifications") { NotificationsScreen(session) { nav.popBackStack() } }
                    composable("providers?edit={edit}", arguments = listOf(navArgument("edit") {
                        type = NavType.StringType
                        defaultValue = ""
                    })) { entry ->
                        val edit = ComicProvider.entries.firstOrNull { it.name == entry.arguments?.getString("edit") }
                        DataProvidersScreen(vm, edit) { nav.popBackStack() }
                    }
                    composable("settings") {
                        SettingsV2Screen(vm, { nav.navigate("backup") }, { nav.navigate("providers") }, language, onLanguage,
                            onUpdates = { nav.navigate("updates") }, onNotifications = { nav.navigate("notifications") },
                            onTutorial = { tutorial = TutorialStep.WELCOME }, onUniverse = session::select, onBack = { nav.popBackStack() })
                    }
                }
                if (step != null) Box(
                    Modifier.matchParentSize().background(PanelPalette.background.copy(alpha = 0.16f))
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                )
            }
            if (step != null) TutorialPanel(step, { tutorial = it }, ::finishTutorial)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun WelcomeScreen(
    vm: PanelViewModel, onBackup: () -> Unit, onProvider: (ComicProvider) -> Unit, onDone: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PanelLogo(Modifier.size(128.dp).align(Alignment.CenterHorizontally), vm.universe)
        Text(stringResource(R.string.ui_start_your_journey), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.provider_welcome), color = PanelPalette.muted)
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.ui_profile_name)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(onClick = { vm.createProfile(name, onDone) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth(),
            colors = panelActionColors()) { Text(stringResource(R.string.provider_guest_start)) }
        ComicProvider.entries.forEach { provider ->
            OutlinedButton(onClick = { vm.createProfile(name) { onProvider(provider) } },
                enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.provider_connect_to, provider.label))
            }
        }
        TextButton(onClick = { vm.createProfile(name, onDone) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.provider_later))
        }
        TextButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_import_backup)) }
    }
}

@Composable private fun LibraryScreen(vm: PanelViewModel, onManual: () -> Unit, onIssue: (String) -> Unit) {
    val strings = LocalContext.current.resources
    val all by vm.issues.collectAsStateWithLifecycle(); var filter by remember { mutableStateOf<ReadingStatus?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(strings.getString(R.string.ui_my_library), style = MaterialTheme.typography.headlineMedium)
        Text(strings.getString(R.string.ui_saved_completed, all.size, all.count { it.status == ReadingStatus.COMPLETED }), color = Color.LightGray)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, onClick = { filter = null }, label = { Text(strings.getString(R.string.ui_all)) })
            ReadingStatus.entries.forEach { status -> FilterChip(filter == status, onClick = { filter = status }, label = { Text(status.label()) }) }
        }
        Button(onClick = onManual) { Text(strings.getString(R.string.ui_add_comic_manually)) }
        val shown = all.filter { filter == null || it.status == filter }
        if (all.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(strings.getString(R.string.ui_your_library_is_empty_add_your_first_comic)) }
        else if (shown.isEmpty()) Text(strings.getString(R.string.ui_no_comics_with_this_status))
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(shown, key = { it.id }) { issue -> IssueCard(issue.title, issue.series, issue.number, issue.image, issue.status.label()) { onIssue(issue.id) } } }
    }
}



@Composable internal fun IssueCard(title: String, series: String, number: String, image: String?, subtitle: String,
    physical: Boolean = false, togglePhysical: (() -> Unit)? = null, onClick: () -> Unit) {
    val strings = LocalContext.current.resources
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = PanelShape.card, border = BorderStroke(1.dp, PanelPalette.border),
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverArt(image, title, Modifier.size(58.dp, 84.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title.displayIssueTitle(strings), style = MaterialTheme.typography.titleMedium)
                val context = listOfNotNull(series.validTitle(), number.takeIf { it.isNotBlank() }?.let { "#$it" }).joinToString(" · ")
                if (context.isNotEmpty()) Text(context, color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                Text(subtitle, color = if (subtitle == ReadingStatus.COMPLETED.label()) PanelPalette.success else PanelPalette.accent,
                    style = MaterialTheme.typography.labelMedium)
            }
            if (togglePhysical != null) CollectionToggle(physical, title, togglePhysical)
            else if (physical) CollectionIcon(true, strings.getString(R.string.in_collection))
        }
    }
}

@Composable private fun ManualScreen(vm: PanelViewModel, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    var title by remember { mutableStateOf("") }; var series by remember { mutableStateOf("") }; var number by remember { mutableStateOf("") }; var year by remember { mutableStateOf("") }; var status by remember { mutableStateOf(ReadingStatus.WANT_TO_READ) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(strings.getString(R.string.ui_add_comic), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(title, { title = it }, label = { Text(strings.getString(R.string.ui_comic_title)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(series, { series = it }, label = { Text(strings.getString(R.string.ui_series)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(number, { number = it }, label = { Text(strings.getString(R.string.ui_issue_number)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(year, { year = it }, label = { Text(strings.getString(R.string.ui_publication_year_ad408)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        StatusPicker(status) { status = it }
        Button(onClick = { vm.addManual(title, series, number, year, status, onDone) }, enabled = title.isNotBlank()) { Text(strings.getString(R.string.ui_save_to_library)) }
    }
}

@Composable internal fun StatusPicker(current: ReadingStatus, showLabel: Boolean = true, onPick: (ReadingStatus) -> Unit) {
    val strings = LocalContext.current.resources
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showLabel) Text(strings.getString(R.string.ui_reading_status), style = MaterialTheme.typography.labelLarge, color = PanelPalette.muted)
        ReadingStatus.entries.forEach { status ->
            val selected = current == status
            val complete = status == ReadingStatus.COMPLETED
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(PanelShape.control)
                    .background(when {
                        selected && complete -> PanelPalette.success.copy(alpha = .13f)
                        selected -> PanelPalette.editorial
                        else -> PanelPalette.raised
                    })
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(status) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RadioButton(selected, onClick = null, colors = RadioButtonDefaults.colors(
                    selectedColor = if (complete) PanelPalette.success else PanelPalette.accent
                ))
                Text(status.label(), style = MaterialTheme.typography.labelLarge,
                    color = if (selected && complete) PanelPalette.success else PanelPalette.ink)
            }
        }
    }
}

@Composable private fun SavedDetails(vm: PanelViewModel, id: String, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    val all by vm.issues.collectAsStateWithLifecycle(); val issue = all.find { it.id == id }
    if (issue == null) { Text(strings.getString(R.string.ui_issue_not_found)); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        issue.image?.let { AsyncImage(it, strings.getString(R.string.ui_cover), Modifier.height(240.dp).fillMaxWidth()) }
        Text(issue.title, style = MaterialTheme.typography.headlineMedium)
        Text(listOf(issue.series, issue.number.takeIf { it.isNotBlank() }?.let { "#$it" }, issue.year?.toString()).filterNotNull().joinToString(" · "))
        issue.description?.let { Text(it) }; issue.publisher?.let { Text(strings.getString(R.string.ui_publisher, it)) }
        Text(strings.getString(R.string.ui_source, issue.source.displayName(strings)))
        StatusPicker(issue.status) { vm.setStatus(issue, it) }
        OutlinedButton(onClick = { vm.remove(issue, onDone) }) { Text(strings.getString(R.string.ui_remove_from_library)) }
    }
}
