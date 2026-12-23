package com.lucafilippi.panelpath

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lucafilippi.panelpath.data.*
import java.time.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadingRemindersTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val store = app.getSharedPreferences("reading_reminders", Context.MODE_PRIVATE)
    private val manager = app.getSystemService(NotificationManager::class.java)

    private suspend fun postedNotification(id: Int): Notification {
        repeat(30) {
            manager.activeNotifications.firstOrNull { it.id == id }?.let { return it.notification }
            delay(100)
        }
        error("Notification $id was not posted")
    }

    @Test fun schedulesRechecksAndPostsAtMostOncePerType() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33)
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val zone = ZoneId.of("America/Sao_Paulo")
        val day = LocalDate.now(zone).plusDays(2)
        var time = day.atTime(10, 0).atZone(zone)
        val reminders = ReadingReminders(app) { time }
        val db = PanelDatabase.get(app, Universe.MARVEL)
        val dao = db.readings()
        val goal = ReadingGoal(name = "Read two", period = GoalPeriod.DAILY.name, target = 2, createdDate = day.toString())
        val issue = SavedIssue(title = "Reminder test comic")
        val originalLanguage = BetaPreferences(app).language

        fun plan(key: String) = store.getString("plan:$key", null)?.let(ZonedDateTime::parse)
        try {
            reminders.select(Universe.MARVEL)
            reminders.save(ReminderPreferences(false, smart = true, evening = true))
            dao.saveGoal(goal)
            reminders.refresh(reset = true)
            assertNull(plan("EVENING"))
            assertFalse(reminders.sendTest())
            reminders.save(ReminderPreferences(true, smart = true, evening = true))
            dao.deleteGoal(goal.id)
            reminders.refresh()
            assertNull(plan("EVENING"))
            dao.saveGoal(goal)
            reminders.refresh()
            assertNull(plan("SMART"))
            val evening = requireNotNull(plan("EVENING"))
            assertTrue(evening.toLocalTime() in LocalTime.of(18, 45)..LocalTime.of(22, 35))
            ReadingReminders(app) { time }.refresh(reset = true)
            assertEquals(evening, plan("EVENING"))
            time = time.withZoneSameLocal(ZoneId.of("Europe/Lisbon"))
            reminders.refresh(reset = true)
            assertEquals(evening.toLocalTime(), plan("EVENING")?.toLocalTime())
            assertEquals(time.zone, plan("EVENING")?.zone)
            time = time.withZoneSameLocal(zone)
            reminders.refresh(reset = true)

            db.issues().insert(issue)
            val completed = ReadingEvent(issueId = issue.id, readDate = day.toString())
            dao.insert(completed)
            dao.saveGoal(goal.copy(target = 1))
            time = evening
            reminders.alarm("EVENING")
            assertNull(plan("EVENING"))
            assertFalse(store.getBoolean("sent:EVENING:$day", false))
            time = evening.minusHours(8)
            dao.saveGoal(goal)
            val smartTime = evening.minusMinutes(45)
            repeat(3) { index ->
                val sample = smartTime.minusDays(index + 1L).plusMinutes(15)
                val event = ReadingEvent(issueId = issue.id, readDate = sample.toLocalDate().toString())
                dao.insert(event)
                dao.insertHabit(ReadingHabit(event.id, sample.toInstant().toEpochMilli()))
            }
            reminders.refresh()
            assertEquals(smartTime, plan("SMART"))
            BetaPreferences(app).chooseLanguage(PanelLanguage.PORTUGUESE)
            time = smartTime
            reminders.alarm("SMART")
            assertTrue(store.getBoolean("sent:SMART:$day", false))
            val posted = postedNotification(1).extras
            val localized = app.withPanelLanguage(PanelLanguage.PORTUGUESE)
            val index = store.getInt("message:MARVEL", -1)
            val titles = listOf(R.string.reminder_marvel_1_title, R.string.reminder_marvel_2_title,
                R.string.reminder_marvel_3_title, R.string.reminder_marvel_4_title, R.string.reminder_marvel_5_title)
            assertEquals(localized.getString(titles[index]), posted.getCharSequence(Notification.EXTRA_TITLE))
            assertNull(plan("EVENING"))
            reminders.alarm("SMART")
            time = evening
            reminders.alarm("EVENING")
            assertFalse(store.getBoolean("sent:EVENING:$day", false))

            time = evening.plusDays(1).withHour(10)
            reminders.refresh()
            val sharedEvening = requireNotNull(plan("EVENING"))
            reminders.select(Universe.DC)
            reminders.refresh(reset = true)
            assertEquals(sharedEvening, plan("EVENING"))
            reminders.select(Universe.MARVEL)
            reminders.refresh()
            assertEquals(sharedEvening, plan("EVENING"))
            time = requireNotNull(plan("EVENING"))
            reminders.alarm("EVENING")
            assertTrue(store.getBoolean("sent:EVENING:${time.toLocalDate()}", false))
            postedNotification(2)
            dao.deleteGoal(goal.id)
            reminders.refresh()
            assertNull(plan("EVENING"))
            assertNull(plan("ROLLOVER"))
            BetaPreferences(app).chooseLanguage(PanelLanguage.ENGLISH)
            assertTrue(reminders.sendTest())
            val title = postedNotification(10).extras.getCharSequence(Notification.EXTRA_TITLE)
            assertEquals("PanelPath notification test", title)
        } finally {
            reminders.save(ReminderPreferences(false, false, false))
            reminders.refresh(reset = true)
            manager.cancelAll()
            dao.deleteGoal(goal.id)
            db.issues().delete(issue)
            store.edit().clear().commit()
            if (originalLanguage != null) BetaPreferences(app).chooseLanguage(originalLanguage)
            else app.getSharedPreferences("beta_onboarding", Context.MODE_PRIVATE).edit().remove("language").commit()
        }
    }
}
