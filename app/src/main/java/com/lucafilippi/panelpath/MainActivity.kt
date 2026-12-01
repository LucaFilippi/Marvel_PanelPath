package com.lucafilippi.panelpath

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import coil.compose.AsyncImage
import com.lucafilippi.panelpath.data.*
import com.lucafilippi.panelpath.security.TokenStore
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
        setContent {
            PanelTheme {
                Surface(color = PanelPalette.background) {
                    if (currentLanguage == null) {
                        LanguageWelcome(PanelLanguage.suggested(resources.configuration.locales[0]), ::selectLanguage)
                    } else {
                        PanelPathApp(beta, currentLanguage, ::selectLanguage)
                    }
                }
            }
        }
    }
}

enum class MembershipMode { ALL, SELECTED, RANGE }

class PanelViewModel(app: Application) : AndroidViewModel(app) {
    private val token = TokenStore(app)
    private fun uiResources(): Resources {
        val context = getApplication<Application>()
        val language = BetaPreferences(context).language ?: PanelLanguage.ENGLISH
        return context.withPanelLanguage(language).resources
    }
    private val appDb = PanelDatabase.get(app)
    private val preferences = AppPreferences(app, appDb)
    val libraryPreferences = preferences.values.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BackupPreferences())
    val backupFiles = BackupFiles(app, BackupRepository(appDb, BuildConfig.VERSION_NAME))
    fun updateLibraryPreferences(transform: (BackupPreferences) -> BackupPreferences) = viewModelScope.launch { preferences.update(transform) }
    suspend fun initializeBackupPreferences() = preferences.initialize()
    val metadataProgress = MutableStateFlow<MetadataProgress?>(null)
    private val library = LibraryRepository(PanelDatabase.get(app).issues(), PanelDatabase.get(app))
    private val sagaRepo = SagaRepository(PanelDatabase.get(app))
    private val readingLog = ReadingLogRepository(PanelDatabase.get(app))
    val readingEvents = readingLog.events.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val readingGoals = readingLog.goals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun recordReadings(issueIds: List<String>, date: java.time.LocalDate, time: java.time.LocalTime?, requestId: String, onDone: () -> Unit) = viewModelScope.launch {
        try {
            PanelDatabase.get(getApplication()).withTransaction {
                issueIds.distinct().forEach { readingLog.record(it, date, time, "$requestId:$it") }
            }
        } catch (e: IllegalArgumentException) { message.value = readingError(e) }
        finally { onDone() }
    }
    fun recordReading(issueId: String, date: java.time.LocalDate, time: java.time.LocalTime?, requestId: String, onDone: () -> Unit) = viewModelScope.launch {
        try { readingLog.record(issueId, date, time, requestId); onDone() } catch (e: IllegalArgumentException) { message.value = readingError(e) }
    }
    fun editReading(id: String, date: java.time.LocalDate, time: java.time.LocalTime?, onDone: () -> Unit) = viewModelScope.launch {
        try { readingLog.edit(id, date, time) } catch (e: IllegalArgumentException) { message.value = readingError(e) } finally { onDone() }
    }
    fun deleteReading(id: String) = viewModelScope.launch { readingLog.delete(id) }
    fun saveReadingGoal(goal: ReadingGoal, onDone: () -> Unit = {}) = viewModelScope.launch {
        try { readingLog.saveGoal(goal); onDone() } catch (e: IllegalArgumentException) { message.value = uiResources().getString(R.string.goal_validation_error) }
    }
    private fun readingError(error: IllegalArgumentException) = uiResources().getString(when (error.message) {
        "A leitura não pode estar no futuro." -> R.string.future_reading_error
        "Quadrinho não encontrado." -> R.string.missing_reading_issue_error
        else -> R.string.reading_validation_error
    })

    fun deleteReadingGoal(id: String) = viewModelScope.launch { readingLog.deleteGoal(id) }
    private val metron = MetronRepository(token, ::uiResources)
    private val metadataRepair = MetadataRepair(appDb, metron::seriesDetail, metron::issue)
    val profile = preferences.values.map { value ->
        value.profileId?.let { LocalProfile(it, value.profileName.orEmpty(), value.profileCreated ?: 0) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val issues = library.issues.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedSeries = sagaRepo.series.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sagas = sagaRepo.sagas.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sagaEntries = sagaRepo.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trackedIssues = sagaRepo.tracked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val hasToken = MutableStateFlow(token.hasToken())
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val searchResults = MutableStateFlow<List<SeriesDto>>(emptyList())
    val searchHasNext = MutableStateFlow(false)
    val issueSearchResults = MutableStateFlow<List<IssueDto>>(emptyList())
    val issueSearchHasNext = MutableStateFlow(false)
    val seriesIssues = MutableStateFlow<List<IssueDto>>(emptyList())
    val issuesHasNext = MutableStateFlow(false)
    val selectedIssue = MutableStateFlow<IssueDto?>(null)
    val selectedSeries = MutableStateFlow<SeriesDto?>(null)
    val importProgress = MutableStateFlow<String?>(null)
    private var importJob: Job? = null
    private var searchJob: Job? = null
    private var query = ""
    private var searchPage = 0
    private var issueSearchPage = 0
    private var seriesId = 0
    private var issuePage = 0

    init { if (hasToken.value) repairMetadata(false) }

    fun repairMetadata(manual: Boolean = true) = viewModelScope.launch {
        if (!hasToken.value) {
            if (manual) metadataProgress.value = MetadataProgress(0, 0, 0, 0, false, uiResources().getString(R.string.ui_configure_the_metron_token_and_try_again))
            return@launch
        }
        try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            metadataRepair.run(manual) { metadataProgress.value = it }
        } } catch (ex: kotlinx.coroutines.CancellationException) { throw ex }
        catch (_: Exception) {
            metadataProgress.value = (metadataProgress.value ?: MetadataProgress(0, 0, 0, 0, false))
                .copy(running = false, warning = uiResources().getString(R.string.ui_metadata_repair_could_not_finish_try_again_later))
        }
    }

    fun clearMessage() { message.value = null }
    fun createProfile(name: String, onDone: () -> Unit) = viewModelScope.launch { if (name.isBlank()) { message.value = uiResources().getString(R.string.ui_enter_a_profile_name); return@launch }; preferences.create(name.trim()); onDone() }
    fun rename(name: String) = viewModelScope.launch { if (name.isNotBlank()) preferences.update { it.copy(profileName = name.trim()) } }
    fun validateToken(candidate: String, onSuccess: () -> Unit = {}) = viewModelScope.launch {
        if (candidate.isBlank()) { message.value = uiResources().getString(R.string.ui_paste_a_metron_token_first); return@launch }
        busy.value = true
        when (val result = metron.validate(candidate.trim())) {
            is ApiResult.Success -> { token.save(candidate.trim()); hasToken.value = true; message.value = uiResources().getString(R.string.ui_metron_token_validated_and_saved); repairMetadata(false); onSuccess() }
            is ApiResult.Failure -> message.value = result.message
        }
        busy.value = false
    }
    fun removeToken() { token.delete(); hasToken.value = false; message.value = uiResources().getString(R.string.ui_token_removed_your_library_is_still_available) }
    fun testToken() = viewModelScope.launch {
        val value = token.read() ?: run { message.value = uiResources().getString(R.string.ui_no_metron_token_configured); hasToken.value = false; return@launch }
        busy.value = true
        message.value = when (val result = metron.validate(value)) { is ApiResult.Success -> uiResources().getString(R.string.ui_metron_connection_works); is ApiResult.Failure -> result.message }
        busy.value = false
    }
    fun addManual(title: String, series: String, number: String, year: String, status: ReadingStatus, onDone: () -> Unit) = viewModelScope.launch {
        if (title.isBlank()) { message.value = uiResources().getString(R.string.ui_comic_title_is_required); return@launch }
        library.add(SavedIssue(title = title.trim(), series = series.trim(), number = number.trim(), year = year.toIntOrNull(), status = status, completedAt = if (status == ReadingStatus.COMPLETED) System.currentTimeMillis() else null))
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

    fun rate(issue: SavedIssue, rating: Int?) = viewModelScope.launch { library.setRating(issue, rating) }
    fun rateRemote(issue: IssueDto, rating: Int?) = viewModelScope.launch { library.setRating(library.ensureRemote(issue), rating) }
    fun setRemoteStatus(issue: IssueDto, status: ReadingStatus) = viewModelScope.launch {
        val canonical = library.ensureRemote(issue); library.setStatus(canonical, status); sagaRepo.recordIssueActivity(canonical.id)
    }
    fun remove(issue: SavedIssue, onDone: () -> Unit) = viewModelScope.launch { library.remove(issue); onDone() }
    fun saveLocalIssue(issue: SavedIssue) = viewModelScope.launch { library.save(issue) }
    fun prepareReading(issue: IssueDto, onReady: (SavedIssue) -> Unit) = viewModelScope.launch { onReady(library.ensureRemote(issue)) }
    fun queueRemote(issue: IssueDto) = viewModelScope.launch { library.queue(library.ensureRemote(issue)) }
    fun queueIssue(issue: SavedIssue) = viewModelScope.launch { library.queue(issue) }
    fun unqueueIssue(issue: SavedIssue) { bulkAction(listOf(issue), "Remove") }
    fun reorderQueue(issues: List<SavedIssue>) = viewModelScope.launch { library.reorderQueue(issues.map { it.id }) }
    fun favoriteSeries(metronId: Int, favorite: Boolean) = viewModelScope.launch { PanelDatabase.get(getApplication()).sagas().setFavorite(metronId, favorite) }
    fun search(text: String) {
        query = text; searchJob?.cancel(); searchResults.value = emptyList(); searchHasNext.value = false; searchPage = 0
        issueSearchResults.value = emptyList(); issueSearchHasNext.value = false; issueSearchPage = 0
        if (text.isBlank()) return
        searchJob = viewModelScope.launch { delay(400); fetchSeriesPage(); fetchSearchIssuePage() }
    }
    fun loadMoreSeries() = viewModelScope.launch { fetchSeriesPage() }
    fun loadMoreSearchIssues() = viewModelScope.launch { fetchSearchIssuePage() }
    private suspend fun fetchSeriesPage() {
        if (query.isBlank() || busy.value || (searchPage > 0 && !searchHasNext.value)) return
        val currentQuery = query
        busy.value = true
        try { when (val result = metron.series(currentQuery, searchPage + 1)) {
            is ApiResult.Success -> if (query == currentQuery) { searchPage++; searchResults.value += result.value.results; searchHasNext.value = result.value.next != null }
            is ApiResult.Failure -> if (query == currentQuery) message.value = result.message
        } } finally { busy.value = false }
    }
    private suspend fun fetchSearchIssuePage() {
        if (query.isBlank() || busy.value || (issueSearchPage > 0 && !issueSearchHasNext.value)) return
        val currentQuery = query
        busy.value = true
        try { when (val result = metron.searchIssues(currentQuery, issueSearchPage + 1)) {
            is ApiResult.Success -> if (query == currentQuery) { issueSearchPage++; issueSearchResults.value += result.value.results; issueSearchHasNext.value = result.value.next != null }
            is ApiResult.Failure -> if (query == currentQuery) message.value = result.message
        } } finally { busy.value = false }
    }
    fun openSeries(id: Int) {
        seriesId = id; issuePage = 0; seriesIssues.value = emptyList(); issuesHasNext.value = false
        selectedSeries.value = null
        viewModelScope.launch { when (val result = metron.seriesDetail(id)) {
            is ApiResult.Success -> { selectedSeries.value = result.value; sagaRepo.fillSeriesMetadata(result.value) }
            is ApiResult.Failure -> message.value = result.message
        } }
        loadMoreIssues()
    }
    fun clearSeriesView(id: Int) { seriesId = id; issuePage = 0; seriesIssues.value = emptyList(); issuesHasNext.value = false; selectedSeries.value = null }
    fun loadMoreIssues() = viewModelScope.launch {
        if (busy.value || (issuePage > 0 && !issuesHasNext.value)) return@launch
        busy.value = true
        when (val result = metron.issues(seriesId, issuePage + 1)) {
            is ApiResult.Success -> {
                issuePage++; seriesIssues.value += result.value.results; issuesHasNext.value = result.value.next != null
                sagaRepo.fillSeriesCover(seriesId, result.value.results.firstOrNull()?.image)
                result.value.results.forEach { if (library.findMetron(it.id) != null) library.ensureRemote(it) }
            }
            is ApiResult.Failure -> message.value = result.message
        }
        busy.value = false
    }
    fun openIssue(id: Int) = viewModelScope.launch {
        busy.value = true; selectedIssue.value = null
        when (val result = metron.issue(id)) { is ApiResult.Success -> selectedIssue.value = result.value; is ApiResult.Failure -> message.value = result.message }
        busy.value = false
    }
    fun saveMetron(issue: IssueDto, onDone: () -> Unit) = viewModelScope.launch {
        val saved = library.ensureRemote(issue, true)
        if (saved.title.validTitle() == null || saved.series.validTitle() == null) repairMetadata(false)
        message.value = uiResources().getString(R.string.ui_issue_saved_to_your_library)
        onDone()
    }
    fun saveSeries(dto: SeriesDto, cover: String? = null) = viewModelScope.launch {
        sagaRepo.saveSeries(dto, cover ?: seriesIssues.value.firstOrNull()?.image)
        if (dto.series.validTitle() == null || dto.volume == null) repairMetadata(false)
        message.value = uiResources().getString(R.string.ui_series_saved_to_your_library)
    }
    fun removeSeries(series: SavedSeries, onDone: () -> Unit) = viewModelScope.launch { sagaRepo.removeSeries(series); onDone() }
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
    fun addRemoteIssueToSaga(sagaId: String, issue: IssueDto, onDone: () -> Unit = {}) = viewModelScope.launch {
        if (sagaRepo.addRemoteIssue(sagaId, issue)) { message.value = uiResources().getString(R.string.ui_issue_added_to_saga); onDone() }
        else message.value = uiResources().getString(R.string.ui_this_issue_is_already_in_that_saga)
    }
    fun addSeriesToSaga(sagaId: String, dto: SeriesDto, mode: MembershipMode,
                        selected: List<IssueDto>, rangeStart: Int?, rangeEnd: Int?, onDone: () -> Unit) {
        importJob?.cancel()
        importJob = viewModelScope.launch {
            importProgress.value = uiResources().getString(R.string.ui_preparing_issues)
            try {
                val chosen = if (mode != MembershipMode.SELECTED) {
                    val gathered = mutableListOf<IssueDto>()
                    var page = 1
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        when (val result = metron.issues(dto.id, page)) {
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
    vm: PanelViewModel = viewModel()
) {
    val strings = LocalContext.current.resources
    val profile by vm.profile.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route.orEmpty()
    var tutorial by rememberSaveable {
        mutableStateOf(if (beta.tutorialFinished) null else TutorialStep.WELCOME)
    }
    val step = tutorial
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
            val compactLabels = LocalDensity.current.fontScale >= 1.6f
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
                                .padding(horizontal = 3.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = if (compactLabels) Arrangement.Center else Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                Modifier.size(44.dp, 28.dp).clip(PanelShape.control)
                                    .background(if (selected) PanelPalette.editorial else Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = null, tint = if (selected) PanelPalette.accent else PanelPalette.muted, modifier = Modifier.size(21.dp))
                            }
                            if (!compactLabels) {
                                Text(label, color = if (selected) PanelPalette.ink else PanelPalette.muted,
                                    style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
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
                    composable("home") { if (profile == null) WelcomeScreen(vm, { nav.navigate("backup") }) { nav.navigate("library") } else LibraryV2Screen(vm, { nav.navigate("manual") }, { nav.navigate("saved/$it") }, { nav.navigate("series/$it") }, { nav.navigate("saga/$it") }, { nav.navigate("settings") }, { nav.navigate("queue") }, { nav.navigate("history") }) }
                    composable("library") { LibraryV2Screen(vm, { nav.navigate("manual") }, { nav.navigate("saved/$it") }, { nav.navigate("series/$it") }, { nav.navigate("saga/$it") }, { nav.navigate("settings") }, { nav.navigate("queue") }, { nav.navigate("history") }) }
                    composable("queue") { ReadingQueueScreen(vm, { nav.navigate("saved/$it") }, { nav.navigate("settings") }) }
                    composable("history") { ReadingHistoryScreen(vm, { nav.navigate("saved/$it") }, { nav.navigate("settings") }) }
                    composable("manual") { ManualScreen(vm) { nav.popBackStack() } }
                    composable("saved/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { SavedDetailsV2Screen(vm, it.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
                    composable("search?target={target}", arguments = listOf(navArgument("target") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        val target = entry.arguments?.getString("target").orEmpty()
                        SearchV2Screen(vm, { nav.navigate("series/$it?target=$target") }, { nav.navigate("issue/$it?target=$target") }, { nav.navigate("settings") })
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
                    composable("settings") {
                        SettingsV2Screen(vm, { nav.navigate("backup") }, language, onLanguage,
                            onTutorial = { tutorial = TutorialStep.WELCOME }, onBack = { nav.popBackStack() })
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

@Composable private fun TokenInput(value: String, onChange: (String) -> Unit) {
    val strings = LocalContext.current.resources
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(value, onChange, label = { Text(strings.getString(R.string.ui_personal_metron_api_token)) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) strings.getString(R.string.ui_hide) else strings.getString(R.string.ui_show)) } })
}

@Composable private fun WelcomeScreen(vm: PanelViewModel, onBackup: () -> Unit, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    var name by remember { mutableStateOf("") }; var token by remember { mutableStateOf("") }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(painterResource(R.drawable.panelpath_logo), contentDescription = null,
            modifier = Modifier.size(148.dp).align(Alignment.CenterHorizontally), contentScale = ContentScale.Fit)
        Text(strings.getString(R.string.ui_start_your_journey), style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(strings.getString(R.string.ui_every_story_has_a_path), color = PanelPalette.muted)
        OutlinedTextField(name, { name = it }, label = { Text(strings.getString(R.string.ui_profile_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text(strings.getString(R.string.ui_panelpath_uses_the_metron_comic_book_database_to_retrieve_co))
        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://metron.cloud/"))) }) { Text(strings.getString(R.string.ui_visit_metron)) }
        TokenInput(token, { token = it })
        Button(onClick = { vm.validateToken(token) { vm.createProfile(name, onDone) } }, enabled = !busy && name.isNotBlank() && token.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(if (busy) strings.getString(R.string.ui_validating) else strings.getString(R.string.ui_validate_token_and_continue)) }
        TextButton(onClick = { vm.createProfile(name, onDone) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(strings.getString(R.string.ui_continue_offline)) }
        TextButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) { Text(strings.getString(R.string.ui_import_backup)) }
        Spacer(Modifier.height(18.dp))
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



@Composable internal fun IssueCard(title: String, series: String, number: String, image: String?, subtitle: String, onClick: () -> Unit) {
    val strings = LocalContext.current.resources
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, PanelPalette.border),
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

@Composable private fun SearchScreen(vm: PanelViewModel, onSeries: (Int) -> Unit, onSettings: () -> Unit) {
    val strings = LocalContext.current.resources
    val hasToken by vm.hasToken.collectAsStateWithLifecycle(); val results by vm.searchResults.collectAsStateWithLifecycle(); val next by vm.searchHasNext.collectAsStateWithLifecycle(); val busy by vm.busy.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(strings.getString(R.string.ui_search_metron), style = MaterialTheme.typography.headlineMedium)
        if (!hasToken) { Text(strings.getString(R.string.ui_online_search_needs_your_personal_metron_token_your_local_li)); Button(onClick = onSettings) { Text(strings.getString(R.string.ui_configure_token)) }; return@Column }
        OutlinedTextField(query, { query = it; vm.search(it) }, label = { Text(strings.getString(R.string.ui_search_marvel_series)) }, modifier = Modifier.fillMaxWidth())
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (query.isNotBlank() && !busy && results.isEmpty()) Text(strings.getString(R.string.ui_no_matching_series_yet))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results, key = { it.id }) { series -> IssueCard(series.series.orEmpty(), series.publisher?.name.orEmpty(), series.yearBegan?.toString().orEmpty(), null, strings.getString(R.string.ui_issues, series.issueCount ?: 0)) { onSeries(series.id) } }
            if (next) item { TextButton(onClick = vm::loadMoreSeries) { Text(strings.getString(R.string.ui_load_more)) } }
        }
    }
}

@Composable private fun SeriesScreen(vm: PanelViewModel, id: Int, onIssue: (Int) -> Unit) {
    val strings = LocalContext.current.resources
    LaunchedEffect(id) { vm.openSeries(id) }
    val issues by vm.seriesIssues.collectAsStateWithLifecycle(); val next by vm.issuesHasNext.collectAsStateWithLifecycle(); val busy by vm.busy.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(strings.getString(R.string.ui_series_issues), style = MaterialTheme.typography.headlineMedium)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!busy && issues.isEmpty()) Text(strings.getString(R.string.ui_no_issues_found))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(issues, key = { it.id }) { issue -> IssueCard(issue.issue ?: issue.series?.name.orEmpty(), issue.series?.name.orEmpty(), issue.number.orEmpty(), issue.image, issue.coverDate?.displayDate(strings).orEmpty()) { onIssue(issue.id) } }
            if (next) item { TextButton(onClick = vm::loadMoreIssues) { Text(strings.getString(R.string.ui_load_more)) } }
        }
    }
}

@Composable private fun RemoteIssueScreen(vm: PanelViewModel, id: Int, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    LaunchedEffect(id) { vm.openIssue(id) }
    val issue by vm.selectedIssue.collectAsStateWithLifecycle(); val busy by vm.busy.collectAsStateWithLifecycle(); val all by vm.issues.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        issue?.let { data ->
            data.image?.let { AsyncImage(it, strings.getString(R.string.ui_cover), Modifier.height(240.dp).fillMaxWidth()) }
            Text(data.issue ?: data.series?.name.orEmpty(), style = MaterialTheme.typography.headlineMedium)
            Text("${data.series?.name.orEmpty()} · #${data.number.orEmpty()}")
            data.coverDate?.let { Text(strings.getString(R.string.ui_cover_date, it.displayDate(strings))) }; data.desc?.let { Text(it) }
            Text(strings.getString(R.string.ui_metadata_metron_comic_book_database))
            val saved = all.find { it.metronId == data.id }
            if (saved == null) Button(onClick = { vm.saveMetron(data, onDone) }) { Text(strings.getString(R.string.ui_add_to_library)) }
            else { Text(strings.getString(R.string.ui_already_saved, saved.status.label())); StatusPicker(saved.status) { vm.setStatus(saved, it) } }
        }
    }
}

@Composable private fun SettingsScreen(vm: PanelViewModel) {
    val strings = LocalContext.current.resources
    val profile by vm.profile.collectAsStateWithLifecycle(); val hasToken by vm.hasToken.collectAsStateWithLifecycle(); val busy by vm.busy.collectAsStateWithLifecycle()
    var name by remember(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }; var token by remember { mutableStateOf("") }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(strings.getString(R.string.ui_settings), style = MaterialTheme.typography.headlineMedium)
        Text(strings.getString(R.string.ui_local_profile), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, label = { Text(strings.getString(R.string.ui_profile_name)) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { vm.rename(name) }, enabled = name.isNotBlank()) { Text(strings.getString(R.string.ui_save_name)) }
        HorizontalDivider()
        Text(strings.getString(R.string.ui_metron_api), style = MaterialTheme.typography.titleLarge)
        Text(if (hasToken) strings.getString(R.string.ui_token_configured) else strings.getString(R.string.ui_no_token_configured))
        TokenInput(token, { token = it })
        Button(onClick = { vm.validateToken(token) { token = "" } }, enabled = token.isNotBlank() && !busy) { Text(if (hasToken) strings.getString(R.string.ui_validate_and_replace) else strings.getString(R.string.ui_validate_and_save)) }
        if (hasToken) { OutlinedButton(onClick = vm::testToken, enabled = !busy) { Text(strings.getString(R.string.ui_test_connection)) }; TextButton(onClick = vm::removeToken) { Text(strings.getString(R.string.ui_remove_token)) } }
        HorizontalDivider()
        Text(strings.getString(R.string.ui_panelpath, BuildConfig.VERSION_NAME))
        Text(strings.getString(R.string.ui_comic_metadata_provided_by_the_metron_comic_book_database))
        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://metron.cloud/docs/"))) }) { Text(strings.getString(R.string.ui_metron_api_documentation)) }
    }
}
