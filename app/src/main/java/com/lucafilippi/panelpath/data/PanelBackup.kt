package com.lucafilippi.panelpath.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.*
import java.time.*
import java.util.UUID

@Entity(tableName = "backup_preferences")
data class BackupPreferences(
    @PrimaryKey val key: Int = 0,
    val profileId: String? = null,
    val profileName: String? = null,
    val profileCreated: Long? = null,
    val libraryTab: Int = 0,
    val libraryFilter: String = LibraryFilter.ALL.name,
    val librarySort: String = LibrarySort.TITLE_ASC.name,
    @ColumnInfo(defaultValue = "0") val foldersView: Boolean = false
)

@Dao interface BackupDao {
    @Query("SELECT * FROM issues ORDER BY id") suspend fun issues(): List<SavedIssue>
    @Query("SELECT * FROM saved_series ORDER BY id") suspend fun series(): List<SavedSeries>
    @Query("SELECT * FROM sagas ORDER BY id") suspend fun sagas(): List<Saga>
    @Query("SELECT * FROM saga_entries ORDER BY position, id") suspend fun entries(): List<SagaEntry>
    @Query("SELECT * FROM saga_tracked_issues ORDER BY position, id") suspend fun tracked(): List<SagaTrackedIssue>
    @Query("SELECT * FROM reading_events ORDER BY createdAt, id") suspend fun events(): List<ReadingEvent>
    @Query("SELECT * FROM reading_goals ORDER BY id") suspend fun goals(): List<ReadingGoal>
    @Query("SELECT * FROM backup_preferences WHERE `key` = 0") fun observePreferences(): Flow<BackupPreferences?>
    @Query("SELECT * FROM backup_preferences WHERE `key` = 0") suspend fun preferences(): BackupPreferences?
    @Upsert suspend fun putPreferences(row: BackupPreferences)
    @Insert suspend fun putIssues(rows: List<SavedIssue>)
    @Insert suspend fun putSeries(rows: List<SavedSeries>)
    @Insert suspend fun putSagas(rows: List<Saga>)
    @Insert suspend fun putEntries(rows: List<SagaEntry>)
    @Insert suspend fun putTracked(rows: List<SagaTrackedIssue>)
    @Insert suspend fun putEvents(rows: List<ReadingEvent>)
    @Insert suspend fun putGoals(rows: List<ReadingGoal>)
    @Query("DELETE FROM sagas") suspend fun clearSagas()
    @Query("DELETE FROM issues") suspend fun clearIssues()
    @Query("DELETE FROM saved_series") suspend fun clearSeries()
    @Query("DELETE FROM reading_goals") suspend fun clearGoals()
}

val BACKUP_MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE issues ADD COLUMN volume INTEGER")
        db.execSQL("ALTER TABLE issues ADD COLUMN publicationDate TEXT")
        db.execSQL("ALTER TABLE saved_series ADD COLUMN volume INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS backup_preferences (`key` INTEGER NOT NULL PRIMARY KEY, profileId TEXT, profileName TEXT, profileCreated INTEGER, libraryTab INTEGER NOT NULL, libraryFilter TEXT NOT NULL, librarySort TEXT NOT NULL)")
    }
}

class AppPreferences(private val context: Context, private val db: PanelDatabase) {
    val values: Flow<BackupPreferences> = flow {
        initialize()
        emitAll(db.backup().observePreferences().filterNotNull())
    }

    suspend fun initialize() {
        if (db.backup().preferences() != null) return
        val profile = ProfileRepository(context).profile.first()
        val legacy = context.getSharedPreferences("library_view", Context.MODE_PRIVATE)
        val filter = legacy.getString("filter", null)?.takeIf { name -> LibraryFilter.entries.any { it.name == name } } ?: LibraryFilter.ALL.name
        val sort = legacy.getString("sort", null)?.takeIf { name -> LibrarySort.entries.any { it.name == name } } ?: LibrarySort.TITLE_ASC.name
        db.withTransaction {
            if (db.backup().preferences() == null) db.backup().putPreferences(BackupPreferences(
                profileId = profile?.id, profileName = profile?.name, profileCreated = profile?.createdAt,
                libraryTab = legacy.getInt("tab", 0).coerceIn(0, 3), libraryFilter = filter, librarySort = sort))
        }
    }

    suspend fun update(transform: (BackupPreferences) -> BackupPreferences) {
        initialize()
        db.withTransaction { db.backup().putPreferences(transform(checkNotNull(db.backup().preferences()))) }
    }

    suspend fun create(name: String) = update { it.copy(profileId = UUID.randomUUID().toString(), profileName = name, profileCreated = System.currentTimeMillis()) }
}

data class PanelBackup(
    val format: String = "PanelPath",
    val schemaVersion: Int = 2,
    val appVersion: String,
    val exportedAt: String = Instant.now().toString(),
    val issues: List<SavedIssue>,
    val series: List<SavedSeries>,
    val sagas: List<Saga>,
    val entries: List<SagaEntry>,
    val tracked: List<SagaTrackedIssue>,
    val events: List<ReadingEvent>,
    val goals: List<ReadingGoal>,
    val preferences: BackupPreferences
) {
    fun summary() = "${issues.size} issues · ${series.size} series · ${sagas.size} sagas · ${events.size} readings · ${goals.size} goals"
}

class BackupRepository(private val db: PanelDatabase, private val version: String) {
    suspend fun snapshot() = db.withTransaction { snapshotRows() }

    private suspend fun snapshotRows(): PanelBackup = with(db.backup()) {
        PanelBackup(appVersion = version, issues = issues().map { it.addCatalogLinks(CatalogLinks()) },
            series = series().map { it.addCatalogLinks(CatalogLinks()) }, sagas = sagas(), entries = entries(),
            tracked = tracked(), events = events(), goals = goals(), preferences = preferences() ?: BackupPreferences())
    }

    suspend fun import(data: PanelBackup, replace: Boolean, safetyCopy: ((PanelBackup) -> Unit)? = null) {
        validateBackup(data)
        db.withTransaction {
            val local = snapshotRows()
            if (replace) {
                requireNotNull(safetyCopy) { "A safety copy is required for restore." }(local)
                replace(data, restorePreferences = true)
            } else merge(local, data)
        }
    }

    internal suspend fun replace(data: PanelBackup, restorePreferences: Boolean) = db.withTransaction {
        with(db.backup()) {
            clearSagas()
            clearIssues()
            clearSeries()
            clearGoals()
            insert(data)
            if (restorePreferences) putPreferences(data.preferences)
        }
    }

    private suspend fun insert(data: PanelBackup) = with(db.backup()) {
        putIssues(data.issues); putSeries(data.series); putSagas(data.sagas); putEntries(data.entries)
        putTracked(data.tracked); putEvents(data.events); putGoals(data.goals)
    }

    private suspend fun merge(local: PanelBackup, incoming: PanelBackup) {
        val issuesById = local.issues.associateBy { it.id }
        val issuesByApi = local.issues.mapNotNull { row -> row.metronId?.let { it to row } }.toMap()
        val seriesById = local.series.associateBy { it.id }
        val seriesByApi = local.series.associateBy { it.metronId }
        val issueIds = incoming.issues.associate { row -> row.id to (row.metronId?.let(issuesByApi::get)?.id ?: issuesById[row.id]?.id ?: row.id) }
        val seriesIds = incoming.series.associate { row -> row.id to (seriesByApi[row.metronId]?.id ?: seriesById[row.id]?.id ?: row.id) }
        require(incoming.issues.none { row -> issuesById[row.id]?.let { it.metronId != row.metronId } == true } &&
            incoming.series.none { row -> seriesById[row.id]?.let { it.metronId != row.metronId } == true }) { "Conflicting issue or series identifiers." }

        val newIssues = incoming.issues.filter { issueIds.getValue(it.id) !in issuesById }
        val newSeries = incoming.series.filter { seriesIds.getValue(it.id) !in seriesById }
        val sagaIds = local.sagas.map { it.id }.toSet()
        val existingEntries = local.entries.associateBy { it.id }
        val newEntries = incoming.entries.filter { it.id !in existingEntries }.map {
            it.copy(seriesId = it.seriesId?.let(seriesIds::getValue), issueId = it.issueId?.let(issueIds::getValue))
        }
        require(incoming.entries.none { row -> existingEntries[row.id]?.let {
            it.sagaId != row.sagaId || it.type != row.type || it.issueId != row.issueId?.let(issueIds::getValue) ||
                it.seriesId != row.seriesId?.let(seriesIds::getValue)
        } == true }) { "Conflicting saga entries." }
        val trackedIds = local.tracked.map { it.id }.toSet()
        val trackedPairs = local.tracked.map { it.entryId to it.issueId }.toMutableSet()
        val newTracked = incoming.tracked.filter { it.id !in trackedIds }.map { it.copy(issueId = issueIds.getValue(it.issueId)) }
            .filter { trackedPairs.add(it.entryId to it.issueId) }
        val eventIds = local.events.map { it.id }.toSet()
        val requests = local.events.map { it.requestId }.toMutableSet()
        val newEvents = incoming.events.filter { it.id !in eventIds && requests.add(it.requestId) }
            .map { it.copy(issueId = issueIds.getValue(it.issueId)) }
        val goalIds = local.goals.map { it.id }.toSet()
        insert(incoming.copy(issues = newIssues, series = newSeries, sagas = incoming.sagas.filter { it.id !in sagaIds },
            entries = newEntries, tracked = newTracked, events = newEvents, goals = incoming.goals.filter { it.id !in goalIds }))

        incoming.series.forEach { row ->
            val current = seriesById[seriesIds.getValue(row.id)] ?: return@forEach
            db.sagas().updateSeries(current.copy(title = current.title.validTitle() ?: row.title.validTitle() ?: current.title,
                favorite = current.favorite || row.favorite, inLibrary = current.inLibrary || row.inLibrary,
                year = current.year ?: row.year, volume = current.volume ?: row.volume, image = current.image ?: row.image,
                publisher = current.publisher ?: row.publisher, description = current.description ?: row.description,
                issueCount = current.issueCount ?: row.issueCount).addCatalogLinks(row.catalogLinks()))
        }
        incoming.issues.forEach { row ->
            val current = issuesById[issueIds.getValue(row.id)] ?: return@forEach
            // A merge is additive. An older backup cannot erase an existing physical copy.
            if (row.collectionOnly) {
                if (row.isInPhysicalCollection && !current.isInPhysicalCollection)
                    db.issues().togglePhysicalCollection(current.id)
                return@forEach
            }
            db.issues().update(current.mergeRatings(row).copy(
                isInPhysicalCollection = current.isInPhysicalCollection || row.isInPhysicalCollection,
                collectionOnly = false, title = current.title.validTitle() ?: row.title.validTitle() ?: current.title,
                series = current.series.validTitle() ?: row.series.validTitle() ?: current.series,
                inLibrary = current.inLibrary || row.inLibrary, queued = current.queued || (row.queued && current.status != ReadingStatus.COMPLETED),
                queuePosition = if (current.queued) current.queuePosition else row.queuePosition,
                credits = current.mergeCredits(row.credits, row.coverVariant),
                year = current.year ?: row.year, volume = current.volume ?: row.volume, publicationDate = current.publicationDate ?: row.publicationDate,
                image = current.image ?: row.image?.takeUnless { current.differentVariant(row.coverVariant) }, description = current.description ?: row.description, publisher = current.publisher ?: row.publisher,
                metronSeriesId = current.metronSeriesId ?: row.metronSeriesId,
                coverVariant = current.coverVariant ?: row.coverVariant,
                seriesStartYear = current.seriesStartYear ?: row.seriesStartYear).addCatalogLinks(row.catalogLinks()))
        }
        val log = ReadingLogRepository(db)
        newEvents.map { it.issueId }.distinct().forEach { log.normalize(it); log.synchronize(it) }
        if (local.preferences.profileId == null && incoming.preferences.profileId != null) db.backup().putPreferences(incoming.preferences)
    }
}
