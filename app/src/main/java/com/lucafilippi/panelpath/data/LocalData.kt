package com.lucafilippi.panelpath.data

import android.content.Context
import androidx.room.*
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

enum class ReadingStatus { WANT_TO_READ, READING, COMPLETED }
enum class SourceType { MANUAL, METRON, GCD, COMIC_VINE }

@Entity(tableName = "issues", indices = [Index(value = ["metronId"], unique = true)])
data class SavedIssue(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val source: SourceType = SourceType.MANUAL,
    val metronId: Int? = null,
    val title: String,
    val series: String = "",
    val number: String = "",
    val year: Int? = null,
    val image: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val status: ReadingStatus = ReadingStatus.WANT_TO_READ,
    val addedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val modifiedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1") val inLibrary: Boolean = true,
    val rating: Int? = null,
    val ratingUpdatedAt: Long? = null,
    val metronSeriesId: Int? = null,
    @ColumnInfo(defaultValue = "0") val queued: Boolean = false,
    @ColumnInfo(defaultValue = "-1") val queuePosition: Int = -1,
    val volume: Int? = null,
    val publicationDate: String? = null,
    val linkedMetronId: Int? = null,
    val gcdId: Int? = null,
    val comicVineId: Int? = null,
    val seriesStartYear: Int? = null,
    val coverVariant: String? = null,
    val storyRating: Int? = null,
    val artworkRating: Int? = null,
    val coverRating: Int? = null,
    val storyRatingUpdatedAt: Long? = null,
    val artworkRatingUpdatedAt: Long? = null,
    val coverRatingUpdatedAt: Long? = null,
    val credits: List<CreatorCredit>? = null,
    @ColumnInfo(defaultValue = "0") val isInPhysicalCollection: Boolean = false,
    // A catalog issue first stored solely to remember ownership must not become a reading candidate.
    @ColumnInfo(defaultValue = "0") val collectionOnly: Boolean = false
)

@Dao interface IssueDao {
    @Query("SELECT * FROM issues WHERE queued = 1 ORDER BY queuePosition, addedAt") suspend fun queuedIssues(): List<SavedIssue>
    @Transaction suspend fun appendQueue(id: String, now: Long) {
        val issue = byId(id) ?: return
        if (issue.queued || issue.status == ReadingStatus.COMPLETED) return
        val existing = queuedIssues()
        existing.forEachIndexed { index, row -> setQueuePosition(row.id, index) }
        setQueued(id, true, existing.size, now)
    }
    @Transaction suspend fun orderQueue(ids: List<String>) { ids.distinct().forEachIndexed { index, id -> setQueuePosition(id, index) } }
    @Query("SELECT * FROM issues ORDER BY modifiedAt DESC") fun observeAll(): Flow<List<SavedIssue>>
    @Query("SELECT * FROM issues WHERE id = :id LIMIT 1") suspend fun byId(id: String): SavedIssue?
    @Query("SELECT * FROM issues WHERE metronId IN (:ids)")
    suspend fun savedCatalogIssues(ids: List<Int>): List<SavedIssue>
    @Query("SELECT * FROM issues WHERE metronId = :id LIMIT 1") suspend fun byMetronId(id: Int): SavedIssue?
    @Query("SELECT * FROM issues WHERE metronId IN (:keys) OR linkedMetronId = :metron OR gcdId = :gcd OR comicVineId = :comicVine")
    suspend fun byCatalogLinks(keys: List<Int>, metron: Int?, gcd: Int?, comicVine: Int?): List<SavedIssue>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(issue: SavedIssue): Long
    @Update suspend fun update(issue: SavedIssue)
    @Delete suspend fun delete(issue: SavedIssue)
    // Leave modifiedAt untouched. It also controls list order and reading undo.
    @Query("UPDATE issues SET isInPhysicalCollection = NOT isInPhysicalCollection WHERE id = :id")
    suspend fun togglePhysicalCollection(id: String)
    @Query("UPDATE issues SET collectionOnly = 0 WHERE id = :id")
    suspend fun includeInReadingCatalog(id: String)
    @Query("UPDATE issues SET collectionOnly = 0, inLibrary = :saved, modifiedAt = :now WHERE id = :id") suspend fun setInLibrary(id: String, saved: Boolean, now: Long)
    @Query("UPDATE issues SET collectionOnly = 0, queued = :queued, queuePosition = :position, modifiedAt = :now WHERE id = :id") suspend fun setQueued(id: String, queued: Boolean, position: Int, now: Long)
    @Query("UPDATE issues SET queuePosition = :position WHERE id = :id") suspend fun setQueuePosition(id: String, position: Int)
    @Query("UPDATE issues SET collectionOnly = 0, status = 'COMPLETED', completedAt = COALESCE(completedAt, :now), modifiedAt = :now, queued = 0, queuePosition = -1 WHERE id = :id") suspend fun complete(id: String, now: Long)
    @Query("UPDATE issues SET collectionOnly = 0, status = :status, completedAt = NULL, modifiedAt = :now WHERE id = :id") suspend fun setUncompleted(id: String, status: ReadingStatus, now: Long)
    @Query("UPDATE issues SET collectionOnly = 0, rating = :rating, ratingUpdatedAt = :ratedAt, modifiedAt = :now WHERE id = :id") suspend fun setRating(id: String, rating: Int?, ratedAt: Long?, now: Long)
    @Query("UPDATE issues SET collectionOnly = 0, storyRating = :score, storyRatingUpdatedAt = :now, modifiedAt = :now WHERE id = :id")
    suspend fun setStoryRating(id: String, score: Int?, now: Long)
    @Query("UPDATE issues SET collectionOnly = 0, artworkRating = :score, artworkRatingUpdatedAt = :now, modifiedAt = :now WHERE id = :id")
    suspend fun setArtworkRating(id: String, score: Int?, now: Long)
    @Query("UPDATE issues SET collectionOnly = 0, coverRating = :score, coverRatingUpdatedAt = :now, modifiedAt = :now WHERE id = :id")
    suspend fun setCoverRating(id: String, score: Int?, now: Long)
    @Query("UPDATE issues SET metronSeriesId = COALESCE(metronSeriesId, :seriesId), image = COALESCE(image, :image), description = COALESCE(description, :description) WHERE id = :id")
    suspend fun fillRemoteMetadata(id: String, seriesId: Int?, image: String?, description: String?)
}

class IssueConverters {
    private val gson = com.google.gson.Gson()
    @TypeConverter fun encodeCredits(value: List<CreatorCredit>?): String? = value?.let { gson.toJson(it) }
    @TypeConverter fun decodeCredits(value: String?): List<CreatorCredit>? =
        value?.let { gson.fromJson(it, Array<CreatorCredit>::class.java).toList() }
    @TypeConverter fun source(value: SourceType) = value.name
    @TypeConverter fun toSource(value: String) = SourceType.valueOf(value)
    @TypeConverter fun status(value: ReadingStatus) = value.name
    @TypeConverter fun toStatus(value: String) = ReadingStatus.valueOf(value)
}

@Database(entities = [SavedIssue::class, SavedSeries::class, Saga::class, SagaEntry::class, SagaTrackedIssue::class, ReadingEvent::class, ReadingGoal::class, BackupPreferences::class, ReadingHabit::class,
    LibraryFolder::class, FolderMember::class], version = 10, exportSchema = true)
@TypeConverters(IssueConverters::class, SagaEntryConverters::class)
abstract class PanelDatabase : RoomDatabase() {
    abstract fun folders(): FolderDao
    abstract fun backup(): BackupDao
    abstract fun readings(): ReadingDao
    abstract fun issues(): IssueDao
    abstract fun sagas(): SagaDao
    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE issues ADD COLUMN inLibrary INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE issues ADD COLUMN rating INTEGER")
                db.execSQL("ALTER TABLE issues ADD COLUMN ratingUpdatedAt INTEGER")
                db.execSQL("ALTER TABLE issues ADD COLUMN metronSeriesId INTEGER")
                db.execSQL("CREATE TABLE IF NOT EXISTS saved_series (id TEXT NOT NULL PRIMARY KEY, metronId INTEGER NOT NULL, title TEXT NOT NULL, publisher TEXT, year INTEGER, image TEXT, description TEXT, issueCount INTEGER, savedAt INTEGER NOT NULL, inLibrary INTEGER NOT NULL DEFAULT 1)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_saved_series_metronId ON saved_series (metronId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sagas (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL, cover TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS saga_entries (id TEXT NOT NULL PRIMARY KEY, sagaId TEXT NOT NULL, type TEXT NOT NULL, seriesId TEXT, issueId TEXT, position INTEGER NOT NULL, FOREIGN KEY(sagaId) REFERENCES sagas(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(seriesId) REFERENCES saved_series(id) ON UPDATE NO ACTION ON DELETE NO ACTION, FOREIGN KEY(issueId) REFERENCES issues(id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saga_entries_sagaId ON saga_entries (sagaId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saga_entries_seriesId ON saga_entries (seriesId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saga_entries_issueId ON saga_entries (issueId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS saga_tracked_issues (id TEXT NOT NULL PRIMARY KEY, entryId TEXT NOT NULL, issueId TEXT NOT NULL, position INTEGER NOT NULL, FOREIGN KEY(entryId) REFERENCES saga_entries(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(issueId) REFERENCES issues(id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saga_tracked_issues_entryId ON saga_tracked_issues (entryId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saga_tracked_issues_issueId ON saga_tracked_issues (issueId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_saga_tracked_issues_entryId_issueId ON saga_tracked_issues (entryId, issueId)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE issues ADD COLUMN queued INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE issues ADD COLUMN queuePosition INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE saved_series ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE issues ADD COLUMN isInPhysicalCollection INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE issues ADD COLUMN collectionOnly INTEGER NOT NULL DEFAULT 0")
            }
        }
        internal const val LEGACY_NAME = "panelpath.db"
        private val instances = mutableMapOf<Universe, PanelDatabase>()

        fun get(context: Context, universe: Universe = Universe.MARVEL): PanelDatabase = synchronized(instances) {
            instances.getOrPut(universe) {
                open(context, "panelpath-${universe.name.lowercase(java.util.Locale.ROOT)}.db")
            }
        }

        internal fun open(context: Context, name: String): PanelDatabase =
            Room.databaseBuilder(context.applicationContext, PanelDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, READING_MIGRATION_3_4,
                    BACKUP_MIGRATION_4_5, CATALOG_MIGRATION_5_6, HABIT_MIGRATION_6_7, RATINGS_MIGRATION_7_8, FOLDER_MIGRATION_8_9, MIGRATION_9_10).build()
    }
}

class LibraryRepository(private val dao: IssueDao, private val db: PanelDatabase? = null) {
    val issues = dao.observeAll()
    suspend fun get(id: String) = dao.byId(id)
    suspend fun refreshSavedIssues(page: List<CatalogIssue>) {
        val byId = page.associateBy { it.id }
        for (batch in byId.keys.chunked(500)) {
            for (saved in dao.savedCatalogIssues(batch)) {
                val dto = byId[saved.metronId] ?: continue
                if (saved.withMetadata(dto).addCatalogLinks(dto.links.withKey(dto.id)) != saved) ensureRemote(dto)
            }
        }
    }
    suspend fun findCatalogIssue(id: Int) = dao.byMetronId(id)
    suspend fun add(issue: SavedIssue, completedNow: Boolean = false): Long {
        if (db == null) return dao.insert(issue)
        return db.withTransaction {
            val result = dao.insert(issue)
            if (result != -1L && issue.status == ReadingStatus.COMPLETED) {
                val instant = issue.completedAt?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()) }
                val event = ReadingEvent(issueId = issue.id, readDate = instant?.toLocalDate()?.toString(),
                    readTime = instant?.toLocalTime()?.withNano(0)?.toString(), automatic = true)
                if (db.readings().insert(event) != -1L && completedNow && instant != null)
                    db.readings().captureHabit(event.id, instant.toInstant())
            }
            result
        }
    }
    suspend fun remove(issue: SavedIssue) = dao.setInLibrary(issue.id, false, System.currentTimeMillis())
    suspend fun save(issue: SavedIssue) = dao.setInLibrary(issue.id, true, System.currentTimeMillis())
    suspend fun setStatus(issue: SavedIssue, status: ReadingStatus) {
        if (db != null) { ReadingLogRepository(db).markStatus(issue.id, status); return }
        val now = System.currentTimeMillis()
        if (status == ReadingStatus.COMPLETED) dao.complete(issue.id, now) else dao.setUncompleted(issue.id, status, now)
        if (status == ReadingStatus.COMPLETED) dao.setQueued(issue.id, false, -1, now)
    }
    suspend fun queue(issue: SavedIssue) = dao.appendQueue(issue.id, System.currentTimeMillis())
    suspend fun unqueue(issue: SavedIssue) = dao.setQueued(issue.id, false, -1, System.currentTimeMillis())
    suspend fun reorderQueue(ids: List<String>) = dao.orderQueue(ids)
    suspend fun setRating(issue: SavedIssue, rating: Int?, category: RatingCategory = RatingCategory.OVERALL) {
        require(rating == null || rating in 0..5)
        val now = System.currentTimeMillis()
        // Only touch the chosen column. The UI may still hold a snapshot from before the last tap.
        when (category) {
            RatingCategory.OVERALL -> dao.setRating(issue.id, rating, now, now)
            RatingCategory.STORY -> dao.setStoryRating(issue.id, rating, now)
            RatingCategory.INTERIOR -> dao.setArtworkRating(issue.id, rating, now)
            RatingCategory.COVER -> dao.setCoverRating(issue.id, rating, now)
        }
    }
    suspend fun togglePhysicalCollection(id: String) = dao.togglePhysicalCollection(id)

    suspend fun togglePhysicalCollection(dto: CatalogIssue) {
        if (db == null) persistRemote(dto, false, togglePhysical = true)
        else db.withTransaction { persistRemote(dto, false, togglePhysical = true) }
    }

    suspend fun ensureRemote(dto: CatalogIssue, inLibrary: Boolean = false): SavedIssue {
        return if (db == null) persistRemote(dto, inLibrary) else db.withTransaction { persistRemote(dto, inLibrary) }
    }

    private suspend fun persistRemote(dto: CatalogIssue, inLibrary: Boolean, togglePhysical: Boolean = false): SavedIssue {
        val provider = requireNotNull(ComicProvider.fromKey(dto.id))
        val links = dto.links.withKey(dto.id)
        val matches = dao.byCatalogLinks(links.keys(), links.metron, links.gcd, links.comicVine)
            .filter { it.catalogLinks().keys().any(links.keys()::contains) }
        val existing = matches.firstOrNull { it.metronId == dto.id }
            ?: matches.singleOrNull()?.takeIf { it.catalogLinks().compatible(links) }
        if (existing != null) {
            if (togglePhysical) {
                dao.togglePhysicalCollection(existing.id)
                return existing.copy(isInPhysicalCollection = !existing.isInPhysicalCollection)
            }
            val enriched = if (existing.metronId == dto.id) existing.withMetadata(dto) else existing.copy(
                image = existing.displayedCover(dto), coverVariant = existing.coverVariant ?: dto.variant,
                credits = existing.mergeCredits(dto.credits, dto.variant)
            )
            val safeLinks = if (matches.size == 1 && existing.catalogLinks().compatible(links)) links else CatalogLinks()
            val updated = enriched.addCatalogLinks(safeLinks).copy(
                inLibrary = existing.inLibrary || inLibrary,
                collectionOnly = existing.collectionOnly && !inLibrary,
                modifiedAt = if (inLibrary && !existing.inLibrary) System.currentTimeMillis() else existing.modifiedAt
            )
            dao.update(updated)
            return updated
        }
        val issue = SavedIssue(source = provider.source, metronId = dto.id, title = dto.officialTitle().orEmpty(),
            series = dto.series?.name.orEmpty(), number = dto.number.orEmpty(),
            year = dto.coverDate?.take(4)?.toIntOrNull(), image = dto.image, description = dto.desc,
            publisher = dto.publisher?.name ?: dto.series?.publisher?.name, inLibrary = inLibrary,
            metronSeriesId = dto.series?.id?.takeIf { ComicProvider.fromKey(it) != null },
            volume = dto.series?.volume, publicationDate = dto.coverDate,
            seriesStartYear = dto.series?.yearBegan, coverVariant = dto.variant, credits = dto.credits,
            isInPhysicalCollection = togglePhysical, collectionOnly = togglePhysical)
            .addCatalogLinks(if (matches.isEmpty()) links else CatalogLinks().withKey(dto.id))
        val inserted = dao.insert(issue)
        return if (inserted == -1L) requireNotNull(dao.byMetronId(dto.id)) else issue
    }
}

fun SavedIssue.withStatus(status: ReadingStatus, now: Long): SavedIssue =
    copy(status = status, completedAt = if (status == ReadingStatus.COMPLETED) completedAt ?: now else null, modifiedAt = now)

private val Context.profileStore by preferencesDataStore("profile")
data class LocalProfile(val id: String, val name: String, val createdAt: Long)
class ProfileRepository(private val context: Context) {
    private val idKey = stringPreferencesKey("id")
    private val nameKey = stringPreferencesKey("name")
    private val createdKey = longPreferencesKey("created")
    val profile: Flow<LocalProfile?> = context.profileStore.data.map { p ->
        p[idKey]?.let { LocalProfile(it, p[nameKey].orEmpty(), p[createdKey] ?: 0L) }
    }
    suspend fun create(name: String) { context.profileStore.edit { p ->
        p[idKey] = UUID.randomUUID().toString(); p[nameKey] = name.trim(); p[createdKey] = System.currentTimeMillis()
    } }
    suspend fun rename(name: String) { context.profileStore.edit { it[nameKey] = name.trim() } }
}
