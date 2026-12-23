package com.lucafilippi.panelpath.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.*
import java.util.UUID

@Entity(tableName = "reading_events", foreignKeys = [ForeignKey(entity = SavedIssue::class,
    parentColumns = ["id"], childColumns = ["issueId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("issueId"), Index("readDate"), Index(value = ["requestId"], unique = true)])
data class ReadingEvent(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val issueId: String,
    val readDate: String? = null,
    val readTime: String? = null,
    val readMonth: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val reread: Boolean = false,
    val automatic: Boolean = false,
    val requestId: String = UUID.randomUUID().toString()
)

enum class GoalPeriod { DAILY, WEEKLY, MONTHLY, YEARLY, LIFETIME }

@Entity(tableName = "reading_habits", foreignKeys = [ForeignKey(entity = ReadingEvent::class,
    parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.CASCADE)])
data class ReadingHabit(@PrimaryKey val eventId: String, val recordedAt: Long)

@Entity(tableName = "reading_goals")
data class ReadingGoal(@PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String, val period: String, val target: Int, val enabled: Boolean = true,
    val createdDate: String = LocalDate.now().toString(), val deadline: String? = null)

data class ReadingUndoEntry(val before: SavedIssue, val after: SavedIssue,
    val eventsBefore: List<ReadingEvent>, val eventsAfter: List<ReadingEvent>,
    val habitsBefore: List<ReadingHabit> = emptyList())

@Dao interface ReadingDao {
    @Query("SELECT id FROM issues WHERE status = 'READING' AND inLibrary = 1 ORDER BY modifiedAt DESC, id LIMIT 1")
    suspend fun ongoingReading(): String?
    @Query("SELECT * FROM issues WHERE id IN (SELECT issueId FROM reading_events)")
    fun observeHistoryIssues(): Flow<List<SavedIssue>>
    @Query("SELECT * FROM reading_events ORDER BY readDate DESC, readTime DESC, createdAt DESC") fun observeEvents(): Flow<List<ReadingEvent>>
    @Query("SELECT * FROM reading_events WHERE issueId = :id ORDER BY createdAt") suspend fun forIssue(id: String): List<ReadingEvent>
    @Query("SELECT * FROM reading_events WHERE id = :id") suspend fun event(id: String): ReadingEvent?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(event: ReadingEvent): Long
    @Update suspend fun update(event: ReadingEvent)
    @Query("DELETE FROM reading_events WHERE id = :id") suspend fun deleteEvent(id: String)
    @Query("SELECT * FROM reading_goals ORDER BY createdDate DESC") fun observeGoals(): Flow<List<ReadingGoal>>
    @Upsert suspend fun saveGoal(goal: ReadingGoal)
    @Query("DELETE FROM reading_goals WHERE id = :id") suspend fun deleteGoal(id: String)
    @Query("SELECT * FROM reading_goals WHERE enabled = 1 AND period = 'DAILY' AND createdDate <= :date AND (deadline IS NULL OR deadline >= :date)")
    suspend fun dailyGoals(date: String): List<ReadingGoal>
    @Query("SELECT COUNT(*) FROM reading_events WHERE readDate = :date") suspend fun countOn(date: String): Int
    @Query("SELECT * FROM reading_habits WHERE recordedAt >= :since") suspend fun recentHabits(since: Long): List<ReadingHabit>
    @Query("SELECT reading_habits.* FROM reading_habits INNER JOIN reading_events ON eventId = reading_events.id WHERE issueId = :id")
    suspend fun habitsForIssue(id: String): List<ReadingHabit>
    @Insert suspend fun insertHabit(habit: ReadingHabit)
    @Query("DELETE FROM reading_habits WHERE eventId = :id") suspend fun removeHabit(id: String)
    @Query("DELETE FROM reading_habits WHERE recordedAt < :since") suspend fun pruneHabits(since: Long)
}

val HABIT_MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS reading_habits (eventId TEXT NOT NULL PRIMARY KEY, recordedAt INTEGER NOT NULL, FOREIGN KEY(eventId) REFERENCES reading_events(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
    }
}

internal suspend fun ReadingDao.captureHabit(eventId: String, now: Instant = Instant.now()) {
    pruneHabits(now.minus(Duration.ofDays(32)).toEpochMilli())
    insertHabit(ReadingHabit(eventId, now.toEpochMilli()))
}

val READING_MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS reading_events (id TEXT NOT NULL PRIMARY KEY, issueId TEXT NOT NULL, readDate TEXT, readTime TEXT, readMonth TEXT, createdAt INTEGER NOT NULL, reread INTEGER NOT NULL, automatic INTEGER NOT NULL, requestId TEXT NOT NULL, FOREIGN KEY(issueId) REFERENCES issues(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_events_issueId ON reading_events(issueId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_events_readDate ON reading_events(readDate)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_reading_events_requestId ON reading_events(requestId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS reading_goals (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, period TEXT NOT NULL, target INTEGER NOT NULL, enabled INTEGER NOT NULL, createdDate TEXT NOT NULL, deadline TEXT)")
        // SQLite localtime uses the device zone. Unknown timestamps remain NULL, never the import date.
        db.execSQL("INSERT OR IGNORE INTO reading_events (id,issueId,readDate,readTime,readMonth,createdAt,reread,automatic,requestId) SELECT 'legacy:'||id,id,CASE WHEN completedAt IS NOT NULL THEN date(completedAt/1000,'unixepoch','localtime') END,CASE WHEN completedAt IS NOT NULL THEN time(completedAt/1000,'unixepoch','localtime') END,NULL,CAST(strftime('%s','now') AS INTEGER)*1000,0,1,'legacy:'||id FROM issues WHERE status='COMPLETED'")
    }
}

/** All event mutations and their canonical issue changes commit together. */
class ReadingLogRepository(private val db: PanelDatabase) {
    val events = db.readings().observeEvents()
    val goals = db.readings().observeGoals()

    /** Snapshots belong inside the write transaction, including for rapid, repeated taps. */
    suspend fun applyIssueAction(ids: List<String>, action: String): List<ReadingUndoEntry> = db.withTransaction {
        require(action in setOf("Read", "Unread", "Reading", "Queue", "Remove"))
        ids.distinct().mapNotNull { id ->
            val before = db.issues().byId(id) ?: return@mapNotNull null
            val eventsBefore = db.readings().forIssue(id)
            val habitsBefore = db.readings().habitsForIssue(id)
            when (action) {
                "Read" -> markStatus(id, ReadingStatus.COMPLETED)
                "Unread" -> markStatus(id, ReadingStatus.WANT_TO_READ)
                "Reading" -> markStatus(id, ReadingStatus.READING)
                "Queue" -> db.issues().appendQueue(id, System.currentTimeMillis())
                "Remove" -> db.issues().setQueued(id, false, -1, System.currentTimeMillis())
            }
            ReadingUndoEntry(before, db.issues().byId(id)!!, eventsBefore, db.readings().forIssue(id), habitsBefore)
        }
    }

    suspend fun undo(entries: List<ReadingUndoEntry>) = db.withTransaction {
        entries.forEach { entry ->
            val current = db.issues().byId(entry.before.id) ?: return@forEach
            val expected = entry.after
            if (current.modifiedAt != expected.modifiedAt || current.status != expected.status || current.completedAt != expected.completedAt ||
                current.queued != expected.queued || current.queuePosition != expected.queuePosition ||
                db.readings().forIssue(current.id).toSet() != entry.eventsAfter.toSet()) return@forEach
            entry.eventsAfter.forEach { db.readings().deleteEvent(it.id) }
            entry.eventsBefore.forEach { db.readings().insert(it) }
            entry.habitsBefore.forEach { db.readings().insertHabit(it) }
            db.issues().update(current.copy(status = entry.before.status, completedAt = entry.before.completedAt,
                queued = entry.before.queued, queuePosition = entry.before.queuePosition, modifiedAt = System.currentTimeMillis()))
            db.sagas().touchSagasForIssue(current.id, System.currentTimeMillis())
        }
    }

    suspend fun record(issueId: String, date: LocalDate, time: LocalTime?, requestId: String = UUID.randomUUID().toString(),
        automatic: Boolean = false, completedNow: Boolean = false) = db.withTransaction {
        require(!date.isAfter(LocalDate.now()) && (date != LocalDate.now() || time == null || !time.isAfter(LocalTime.now()))) { "A leitura não pode estar no futuro." }
        require(db.issues().byId(issueId) != null) { "Quadrinho não encontrado." }
        val previous = db.readings().forIssue(issueId)
        val event = ReadingEvent(issueId = issueId, readDate = date.toString(), readTime = time?.withNano(0)?.toString(),
            reread = previous.isNotEmpty(), automatic = automatic, requestId = requestId)
        if (db.readings().insert(event) != -1L) {
            val now = LocalDateTime.now()
            if (completedNow && date == now.toLocalDate() && time != null &&
                !date.atTime(time).isBefore(now.minusMinutes(15))) db.readings().captureHabit(event.id)
            normalize(issueId)
            synchronize(issueId)
        }
    }

    suspend fun edit(id: String, date: LocalDate, time: LocalTime?) = db.withTransaction {
        require(!date.isAfter(LocalDate.now()) && (date != LocalDate.now() || time == null || !time.isAfter(LocalTime.now()))) { "A leitura não pode estar no futuro." }
        val event = db.readings().event(id) ?: return@withTransaction
        if (event.readDate != date.toString() || event.readTime != time?.withNano(0)?.toString()) db.readings().removeHabit(id)
        db.readings().update(event.copy(readDate = date.toString(), readTime = time?.withNano(0)?.toString(), readMonth = null))
        normalize(event.issueId); synchronize(event.issueId)
    }

    suspend fun delete(id: String) = db.withTransaction {
        val event = db.readings().event(id) ?: return@withTransaction
        db.readings().deleteEvent(id)
        normalize(event.issueId); synchronize(event.issueId)
    }

    suspend fun markStatus(issueId: String, status: ReadingStatus) = db.withTransaction {
        val issue = db.issues().byId(issueId) ?: return@withTransaction
        if (status == ReadingStatus.COMPLETED) {
            if (issue.status != ReadingStatus.COMPLETED) {
                val now = LocalDateTime.now()
                record(issueId, now.toLocalDate(), now.toLocalTime(), automatic = true, completedNow = true)
            }
        } else {
            // Unread reverses automatic completions, but preserves explicitly recorded rereading history.
            db.readings().forIssue(issueId).filter { it.automatic }.forEach { db.readings().deleteEvent(it.id) }
            normalize(issueId)
            if (db.readings().forIssue(issueId).isEmpty()) db.issues().setUncompleted(issueId, status, System.currentTimeMillis())
            else synchronize(issueId)
        }
        db.sagas().touchSagasForIssue(issueId, System.currentTimeMillis())
    }

    suspend fun normalize(issueId: String) {
        val ordered = db.readings().forIssue(issueId).sortedWith(compareBy<ReadingEvent> { it.readDate ?: it.readMonth ?: "" }.thenBy { it.readTime ?: "" }.thenBy { it.createdAt }.thenBy { it.id })
        ordered.forEachIndexed { index, event -> if (event.reread != (index > 0)) db.readings().update(event.copy(reread = index > 0)) }
    }

    internal suspend fun synchronize(issueId: String) {
        val issue = db.issues().byId(issueId) ?: return
        val records = db.readings().forIssue(issueId)
        val latest = records.filter { it.readDate != null }.maxWithOrNull(compareBy<ReadingEvent> { it.readDate }.thenBy { it.readTime ?: "" })
        val instant = latest?.let { LocalDate.parse(it.readDate).atTime(it.readTime?.let(LocalTime::parse) ?: LocalTime.MIDNIGHT).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        db.issues().update(issue.copy(collectionOnly = false, status = if (records.isEmpty()) ReadingStatus.WANT_TO_READ else ReadingStatus.COMPLETED,
            completedAt = instant, queued = if (records.isEmpty()) issue.queued else false,
            queuePosition = if (records.isEmpty()) issue.queuePosition else -1, modifiedAt = System.currentTimeMillis()))
        db.sagas().touchSagasForIssue(issueId, System.currentTimeMillis())
    }

    suspend fun saveGoal(goal: ReadingGoal) {
        require(goal.target > 0 && goal.name.isNotBlank())
        GoalPeriod.valueOf(goal.period)
        goal.deadline?.let { require(!LocalDate.parse(it).isBefore(LocalDate.parse(goal.createdDate))) }
        db.readings().saveGoal(goal)
    }
    suspend fun deleteGoal(id: String) = db.readings().deleteGoal(id)
}
