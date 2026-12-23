package com.lucafilippi.panelpath.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.*

@RunWith(AndroidJUnit4::class)
class ReadingLogDatabaseTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun open(name: String) = Room.databaseBuilder(context, PanelDatabase::class.java, name)
        .addMigrations(PanelDatabase.MIGRATION_1_2, PanelDatabase.MIGRATION_2_3, READING_MIGRATION_3_4, BACKUP_MIGRATION_4_5, CATALOG_MIGRATION_5_6, HABIT_MIGRATION_6_7, RATINGS_MIGRATION_7_8, FOLDER_MIGRATION_8_9, PanelDatabase.MIGRATION_9_10).build()

    @Test fun habitsTrackLocalCompletionsAndFollowUndoButExcludeRestoredOrBackdatedEvents() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PanelDatabase::class.java).build()
        try {
            val log = ReadingLogRepository(db)
            val dao = db.readings()
            val issue = SavedIssue(title = "Habits")
            db.issues().insert(issue)
            val now = LocalDateTime.now().minusSeconds(1)
            log.record(issue.id, now.toLocalDate().minusDays(1), now.toLocalTime(), completedNow = true)
            dao.insert(ReadingEvent(issueId = issue.id, readDate = now.toLocalDate().toString(), readTime = now.toLocalTime().toString()))
            assertTrue(dao.habitsForIssue(issue.id).isEmpty())
            log.record(issue.id, now.toLocalDate(), now.toLocalTime(), completedNow = true)
            val habit = dao.habitsForIssue(issue.id).single()
            log.edit(habit.eventId, now.toLocalDate().minusDays(2), now.toLocalTime())
            assertTrue(dao.habitsForIssue(issue.id).isEmpty())

            val fresh = SavedIssue(title = "Undo capture")
            db.issues().insert(fresh)
            log.markStatus(fresh.id, ReadingStatus.COMPLETED)
            val original = dao.habitsForIssue(fresh.id).single()
            val undo = log.applyIssueAction(listOf(fresh.id), "Unread")
            assertTrue(dao.habitsForIssue(fresh.id).isEmpty())
            log.undo(undo)
            assertEquals(listOf(original), dao.habitsForIssue(fresh.id))
            dao.deleteEvent(original.eventId)
            assertTrue(dao.habitsForIssue(fresh.id).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun migrationPreservesUnknownDatesRatingsMembershipAndIdentifiers() = runBlocking {
        val name = "analytics-migration.db"
        context.deleteDatabase(name)
        val schema = JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open("com.lucafilippi.panelpath.data.PanelDatabase/3.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        val sqlite = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        try {
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.getJSONArray("indices")
                for (i in 0 until indices.length()) sqlite.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            sqlite.execSQL("INSERT INTO issues (id,source,title,series,number,status,addedAt,completedAt,modifiedAt,inLibrary,rating) VALUES ('known','MANUAL','Known','Series','1','COMPLETED',10,100000,20,1,0),('unknown','MANUAL','Unknown','','2','COMPLETED',10,NULL,20,1,5)")
            sqlite.execSQL("INSERT INTO sagas VALUES ('s','Saga','Description','custom-cover',1,2)")
            sqlite.execSQL("INSERT INTO saga_entries VALUES ('e','s','ISSUE',NULL,'known',9)")
            sqlite.version = 3
        } finally { sqlite.close() }
        var db = open(name)
        try {
            val events = db.readings().observeEvents().first()
            assertEquals(2, events.size)
            assertNull(events.single { it.issueId == "unknown" }.readDate)
            assertNull(events.single { it.issueId == "unknown" }.readTime)
            val expected = Instant.ofEpochMilli(100000).atZone(ZoneId.systemDefault())
            assertEquals(expected.toLocalDate().toString(), events.single { it.issueId == "known" }.readDate)
            assertEquals(0, db.issues().byId("known")!!.rating)
            assertEquals("custom-cover", db.sagas().sagaById("s")!!.cover)
            assertEquals(9, db.sagas().entriesFor("s").single().position)
            db.close(); db = open(name)
            assertEquals(2, db.readings().observeEvents().first().size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun automaticCompletionIsIdempotentAndUnreadReversesAutomaticEvent() = runBlocking {
        val name = "analytics-auto.db"; context.deleteDatabase(name)
        val db = open(name)
        try {
            val library = LibraryRepository(db.issues(), db)
            val issue = SavedIssue(id = "a", title = "Issue", queued = true, queuePosition = 0)
            library.add(issue)
            library.setStatus(issue, ReadingStatus.COMPLETED)
            library.setStatus(issue, ReadingStatus.COMPLETED)
            val event = db.readings().forIssue("a").single()
            assertNotNull(event.readDate); assertNotNull(event.readTime); assertFalse(event.reread)
            assertFalse(db.issues().byId("a")!!.queued)
            library.setStatus(issue, ReadingStatus.WANT_TO_READ)
            assertTrue(db.readings().forIssue("a").isEmpty())
            assertNull(db.issues().byId("a")!!.completedAt)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun retroactiveReadRereadEditsDeletesAndGoalsSurviveReopening() = runBlocking {
        val name = "analytics-events.db"; context.deleteDatabase(name)
        var db = open(name)
        try {
            val issue = SavedIssue(id = "a", title = "Issue", rating = 4)
            db.issues().insert(issue)
            var repo = ReadingLogRepository(db)
            val yesterday = LocalDate.now().minusDays(1)
            repo.record("a", yesterday, null, "request-1")
            repo.record("a", yesterday, null, "request-1")
            assertEquals(1, db.readings().forIssue("a").size)
            repo.record("a", LocalDate.now(), LocalTime.NOON.takeIf { LocalTime.now() > it }, "request-2")
            assertEquals(2, db.readings().forIssue("a").size)
            assertEquals(1, db.readings().forIssue("a").count { it.reread })
            val first = db.readings().forIssue("a").single { it.requestId == "request-1" }
            repo.edit(first.id, yesterday.minusDays(1), LocalTime.of(10, 30))
            assertEquals(yesterday.minusDays(1).toString(), db.readings().event(first.id)!!.readDate)
            val goal = ReadingGoal(name = "Month", period = "MONTHLY", target = 12)
            repo.saveGoal(goal)
            db.close(); db = open(name); repo = ReadingLogRepository(db)
            assertEquals(2, db.readings().forIssue("a").size)
            assertEquals(12, db.readings().observeGoals().first().single().target)
            repo.saveGoal(goal.copy(enabled = false))
            assertFalse(db.readings().observeGoals().first().single().enabled)
            val second = db.readings().forIssue("a").single { it.requestId == "request-2" }
            repo.delete(second.id)
            assertEquals(ReadingStatus.COMPLETED, db.issues().byId("a")!!.status)
            repo.delete(first.id)
            assertEquals(ReadingStatus.WANT_TO_READ, db.issues().byId("a")!!.status)
            assertEquals(4, db.issues().byId("a")!!.rating)
            repo.deleteGoal(goal.id)
            assertTrue(db.readings().observeGoals().first().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun manualRereadIsNotLostWhenStatusIsChangedAndFutureDatesAreRejected() = runBlocking {
        val name = "analytics-integrity.db"; context.deleteDatabase(name)
        val db = open(name)
        try {
            db.issues().insert(SavedIssue(id = "a", title = "Issue"))
            val repo = ReadingLogRepository(db)
            repo.record("a", LocalDate.now().minusDays(2), null)
            repo.markStatus("a", ReadingStatus.WANT_TO_READ)
            assertEquals(1, db.readings().forIssue("a").size)
            assertEquals(ReadingStatus.COMPLETED, db.issues().byId("a")!!.status)
            try { repo.record("a", LocalDate.now().plusDays(1), null); fail("Future date was accepted") } catch (_: IllegalArgumentException) { }
            assertEquals(1, db.readings().forIssue("a").size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun undoRestoresReadingEventsAndQueueWithoutUndoingSupersedingChanges() = runBlocking {
        val name = "analytics-undo.db"; context.deleteDatabase(name)
        val db = open(name)
        try {
            db.issues().insert(SavedIssue(id = "a", title = "Issue", queued = true, queuePosition = 0, rating = 5))
            val repo = ReadingLogRepository(db)
            val completion = repo.applyIssueAction(listOf("a", "a"), "Read")
            assertEquals(1, db.readings().forIssue("a").size)
            repo.undo(completion)
            assertTrue(db.readings().forIssue("a").isEmpty())
            assertTrue(db.issues().byId("a")!!.queued)
            assertEquals(5, db.issues().byId("a")!!.rating)
            val removal = repo.applyIssueAction(listOf("a"), "Remove")
            repo.undo(removal)
            assertTrue(db.issues().byId("a")!!.queued)
            val read = repo.applyIssueAction(listOf("a"), "Read")
            repo.record("a", LocalDate.now().minusDays(1), null)
            repo.undo(read)
            assertEquals(2, db.readings().forIssue("a").size)
            assertEquals(ReadingStatus.COMPLETED, db.issues().byId("a")!!.status)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun repeatedReadActionUndoDoesNotUndoAnEarlierCompletion() = runBlocking {
        val name = "analytics-repeated-undo.db"; context.deleteDatabase(name)
        val db = open(name)
        try {
            db.issues().insert(SavedIssue(id = "a", title = "Issue"))
            val repo = ReadingLogRepository(db)
            repo.applyIssueAction(listOf("a"), "Read")
            val repeated = repo.applyIssueAction(listOf("a"), "Read")
            repo.undo(repeated)
            assertEquals(1, db.readings().forIssue("a").size)
            assertEquals(ReadingStatus.COMPLETED, db.issues().byId("a")!!.status)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
