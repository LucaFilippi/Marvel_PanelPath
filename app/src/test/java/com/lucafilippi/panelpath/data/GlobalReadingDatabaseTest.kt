package com.lucafilippi.panelpath.data

import android.Manifest
import android.content.Context
import com.lucafilippi.panelpath.ReadingReminders
import com.lucafilippi.panelpath.ReminderPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.StringWriter
import java.time.LocalDate
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class GlobalReadingDatabaseTest {
    @Test fun migrateEditReopenAndRestore() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        fun open() = Universe.entries.associateWith { PanelDatabase.open(app, "test-$it.db") }
        var databases = open()
        fun storage() = UniverseStorage(app, "test", databases::getValue)
        val today = LocalDate.now()
        val day = today.toString()
        val goal = ReadingGoal(name = "Daily", period = "DAILY", target = 5)
        try {
            val first = storage()
            for ((home, db) in databases) {
                db.issues().insert(SavedIssue(id = "same", title = home.label, publisher = home.label))
                repeat(if (home == Universe.MARVEL) 2 else 3) {
                    db.readings().insert(ReadingEvent(id = "same:$it", issueId = "same", readDate = day))
                }
            }
            databases.getValue(Universe.DC).readings().saveGoal(goal)
            first.initialize()
            assertEquals(listOf(goal), first.reading.dailyGoals(day))
            assertEquals(5, first.reading.countOn(day))
            val backup = StringWriter().also { writeUniverseBackup(first.backup(), it) }.toString()
            val changed = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(10000) { first.reading.events.first { rows -> rows.count { it.readDate == day } == 4 } }
            }
            first.reading.edit("DC:same:0", today.minusDays(1), null)
            assertEquals(5, changed.await().size)
            first.reading.delete("DC:same:0")
            assertNotNull(databases.getValue(Universe.MARVEL).readings().event("same:0"))
            databases.values.forEach { it.close() }
            databases = open()
            val second = storage()
            second.initialize()
            assertEquals(4, second.reading.events.first().size)
            assertEquals(listOf(goal), second.reading.goals.first().active)
            val old = readUniverseBackup(backup.byteInputStream()).copy(globalGoals = false)
            second.import(old, replace = true) {}
            second.import(old, replace = false) {}
            assertEquals(5, second.reading.events.first().size)
            val conflicting = old.copy(universes = old.universes.mapValues { (home, rows) ->
                if (home == Universe.DC) rows.copy(goals = listOf(goal.copy(target = 6))) else rows
            })
            second.import(conflicting, replace = true) {}
            val state = second.reading.goals.first()
            assertEquals(setOf("DAILY"), state.conflicts)
            second.chooseGoals(state, state.choices.filter { it.home == Universe.DC }.toSet())
            second.initialize()
            assertEquals(6, second.reading.goals.first().active.single().target)
            val scoped = second.backup(Universe.DC)
            second.import(scoped, replace = true) {}
            assertEquals(6, second.reading.dailyGoals(day).single().target)
            assertEquals(5, second.reading.countOn(day))
            val legacy = scoped.universes.getValue(Universe.DC).copy(schemaVersion = 2,
                issues = listOf(SavedIssue(id = "old", title = "Old", publisher = "DC")),
                events = listOf(ReadingEvent(id = "old", issueId = "old", readDate = day)))
            val json = StringWriter().also { writeBackup(legacy, it) }.toString()
            second.import(readUniverseBackup(json.byteInputStream()), replace = true) {}
            assertEquals(1, second.reading.countOn(day))
            assertEquals(Universe.DC, second.reading.events.first().single().id.readingUniverse())
            assertEquals(6, second.reading.dailyGoals(day).single().target)
        } finally {
            databases.values.forEach { it.close() }
        }
    }

    @Test fun alarmRechecksDcReadingsWhileMarvelIsSelected() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val prefs = app.getSharedPreferences("reading_reminders", Context.MODE_PRIVATE)
        var now = ZonedDateTime.now().withHour(10)
        val reminders = ReadingReminders(app) { now }
        reminders.select(Universe.MARVEL)
        reminders.save(ReminderPreferences(true, smart = false, evening = true))
        PanelDatabase.get(app, Universe.MARVEL).readings().saveGoal(ReadingGoal(name = "Daily", period = "DAILY", target = 1))
        reminders.refresh()
        now = ZonedDateTime.parse(requireNotNull(prefs.getString("plan:EVENING", null)))
        val dc = PanelDatabase.get(app, Universe.DC)
        dc.issues().insert(SavedIssue(id = "dc", title = "DC"))
        dc.readings().insert(ReadingEvent(issueId = "dc", readDate = now.toLocalDate().toString()))
        reminders.alarm("EVENING")
        assertFalse(prefs.contains("sent:EVENING:${now.toLocalDate()}"))
        assertFalse(prefs.contains("plan:EVENING"))
    }
}
