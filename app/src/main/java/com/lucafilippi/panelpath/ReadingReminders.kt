package com.lucafilippi.panelpath

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.toArgb
import androidx.room.withTransaction
import com.lucafilippi.panelpath.data.*
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class ReminderPreferences(val enabled: Boolean, val smart: Boolean, val evening: Boolean) {
    fun allows(kind: ReminderKind) = enabled && when (kind) {
        ReminderKind.SMART -> smart
        ReminderKind.EVENING -> evening
    }
}

internal class ReadingReminders(context: Context, private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }) {
    private val app = context.applicationContext
    private val reading = GlobalReading { PanelDatabase.get(app, it) }
    private val store = app.getSharedPreferences("reading_reminders", Context.MODE_PRIVATE)
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val alarms = app.getSystemService(AlarmManager::class.java)
    val universe: Universe? get() = Universe.entries.find { it.name == store.getString("universe", null) }
    val preferences: ReminderPreferences get() = ReminderPreferences(
        store.getBoolean("enabled", false), store.getBoolean("smart", true), store.getBoolean("evening", true))

    fun save(value: ReminderPreferences) {
        store.edit().putBoolean("enabled", value.enabled).putBoolean("smart", value.smart)
            .putBoolean("evening", value.evening).apply()
    }

    fun select(universe: Universe) {
        store.edit().putString("universe", universe.name).apply()
    }

    fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    suspend fun refresh(reset: Boolean = false) = lock.withLock {
        withContext(Dispatchers.IO) {
            if (reset) cancelAll()
            reconcile(clock())
        }
    }

    private suspend fun reconcile(now: ZonedDateTime) {
        val selected = universe
        val prefs = preferences
        if (selected == null || !prefs.enabled || (!prefs.smart && !prefs.evening) || !canNotify()) {
            cancelAll()
            return
        }
        val day = now.toLocalDate()
        val goals = reading.dailyGoals(day.toString())
        if (goals.isEmpty()) {
            cancelAll()
            return
        }
        schedule(ROLLOVER, day.plusDays(1).atStartOfDay(now.zone))
        val unmet = ReminderPolicy.hasUnmetGoal(goals, reading.countOn(day.toString()))
        for (kind in ReminderKind.entries) {
            val candidate = if (unmet && prefs.allows(kind) && !sent(kind, day))
                plannedTime(kind, now) else null
            val last = lastSent()
            val time = candidate?.takeIf { last == null || Duration.between(last, it.toInstant()) >= ReminderPolicy.spacing }
            when {
                time == null -> cancelAlarm(kind.name)
                time.isAfter(now) -> schedule(kind.name, time)
                !ReminderPolicy.isDue(time, now) || plan(kind.name) != time -> cancelAlarm(kind.name)
            }
        }
    }

    private suspend fun plannedTime(kind: ReminderKind, now: ZonedDateTime): ZonedDateTime? {
        val day = now.toLocalDate()
        val time = when (kind) {
            ReminderKind.SMART -> {
                val since = day.minusDays(29).atStartOfDay(now.zone).toInstant().toEpochMilli()
                ReminderPolicy.habitualTime(reading.recentHabits(since), now)
            }
            ReminderKind.EVENING -> {
                val key = "evening:$day"
                val minute = store.getInt(key, -1).takeIf { it >= 0 } ?: ReminderPolicy.eveningMinute().also {
                    if (!store.edit().putInt(key, it).commit()) return null
                }
                LocalTime.ofSecondOfDay(minute * 60L)
            }
        }
        return time?.let { day.atTime(it).atZone(now.zone) }
    }

    private fun intent(key: String) = Intent(app, ReadingReminderReceiver::class.java).setAction("$ALARM.$key")
    private fun pending(key: String, flags: Int) =
        PendingIntent.getBroadcast(app, 0, intent(key), flags or PendingIntent.FLAG_IMMUTABLE)
    private fun plan(key: String) = store.getString("plan:$key", null)?.let(ZonedDateTime::parse)

    private fun schedule(key: String, at: ZonedDateTime) {
        if (plan(key) == at && pending(key, PendingIntent.FLAG_NO_CREATE) != null) return
        if (!store.edit().putString("plan:$key", at.toString()).commit()) return
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(),
            checkNotNull(pending(key, PendingIntent.FLAG_UPDATE_CURRENT)))
    }

    private fun cancelAlarm(key: String) {
        pending(key, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() }
        if (store.contains("plan:$key")) store.edit().remove("plan:$key").apply()
    }

    private fun cancelAll() {
        ReminderKind.entries.forEach { cancelAlarm(it.name) }
        cancelAlarm(ROLLOVER)
    }

    private fun sent(kind: ReminderKind, day: LocalDate) = store.getBoolean("sent:$kind:$day", false)
    private fun lastSent() = store.getLong("lastSent", 0).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    suspend fun alarm(key: String) = lock.withLock {
        withContext(Dispatchers.IO) {
            val expected = plan(key) ?: return@withContext
            val now = clock()
            // A broadcast already in flight may belong to a replaced alarm.
            if (now.zone == expected.zone && now.isBefore(expected)) return@withContext
            cancelAlarm(key)
            val kind = ReminderKind.entries.find { it.name == key }
            if (kind != null && ReminderPolicy.isDue(expected, now)) deliver(kind, expected)
            reconcile(clock())
        }
    }

    private suspend fun deliver(kind: ReminderKind, expected: ZonedDateTime) {
        val selected = universe ?: return
        PanelDatabase.get(app, Universe.MARVEL).withTransaction {
            PanelDatabase.get(app, Universe.DC).withTransaction delivery@{
                val now = clock()
                val day = now.toLocalDate()
                val hasGoal = ReminderPolicy.hasUnmetGoal(reading.dailyGoals(day.toString()), reading.countOn(day.toString()))
                if (!hasGoal || plannedTime(kind, now) != expected || !ReminderPolicy.isDue(expected, now) ||
                    universe != selected || !preferences.allows(kind) || !canNotify() ||
                    !ReminderPolicy.canSend(sent(kind, day), lastSent(), now.toInstant())) return@delivery
                val previous = store.getInt("message:$selected", -1)
                val index = ReminderPolicy.messageIndex(previous)
                val text = reminderMessage(selected, index)
                // Persist before posting so process death or a duplicate broadcast cannot post twice.
                val saved = store.edit().putBoolean("sent:$kind:$day", true)
                    .putLong("lastSent", now.toInstant().toEpochMilli()).putInt("message:$selected", index).commit()
                if (saved) post(selected, text.first, text.second, kind.ordinal + 1)
            }
        }
    }

    fun sendTest(): Boolean {
        val selected = universe ?: return false
        return preferences.enabled && post(selected, R.string.reminder_test_title, R.string.reminder_test_body, 10)
    }

    @SuppressLint("MissingPermission") // canNotify checks OS permission and both system switches.
    private fun post(universe: Universe, title: Int, body: Int, id: Int): Boolean {
        if (!canNotify()) return false
        val strings = app.withPanelLanguage(BetaPreferences(app).language ?: PanelLanguage.ENGLISH).resources
        notifications.createNotificationChannel(NotificationChannel(CHANNEL,
            strings.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val launch = Intent(app, MainActivity::class.java).setAction(OPEN)
            .putExtra(EXTRA_UNIVERSE, universe.name)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(app, universe.ordinal, launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val message = strings.getString(body)
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.panelpath_monochrome_icon).setContentTitle(strings.getString(title))
            .setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(false)
            .setColor(colorsFor(universe).brand.toArgb())
            .build()
        return try {
            notifications.notify(id, notification)
            true
        } catch (_: SecurityException) { false }
    }

    companion object {
        const val OPEN = "com.lucafilippi.panelpath.OPEN_READING_REMINDER"
        const val EXTRA_UNIVERSE = "universe"
        const val CHANNEL = "reading_reminders"
        const val ALARM = "com.lucafilippi.panelpath.REMINDER"
        private const val ROLLOVER = "ROLLOVER"
        private val lock = Mutex()
    }
}

class ReadingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminders = ReadingReminders(context)
                if (action.startsWith("${ReadingReminders.ALARM}."))
                    reminders.alarm(action.substringAfterLast('.'))
                else reminders.refresh(reset = true)
            } catch (failure: Exception) {
                android.util.Log.e("PanelPath", "Could not refresh reading reminders", failure)
            } finally {
                result.finish()
            }
        }
    }
}

private fun reminderMessage(universe: Universe, index: Int): Pair<Int, Int> = when (universe) {
    Universe.MARVEL -> listOf(
        R.string.reminder_marvel_1_title to R.string.reminder_marvel_1_body,
        R.string.reminder_marvel_2_title to R.string.reminder_marvel_2_body,
        R.string.reminder_marvel_3_title to R.string.reminder_marvel_3_body,
        R.string.reminder_marvel_4_title to R.string.reminder_marvel_4_body,
        R.string.reminder_marvel_5_title to R.string.reminder_marvel_5_body)
    Universe.DC -> listOf(
        R.string.reminder_dc_1_title to R.string.reminder_dc_1_body,
        R.string.reminder_dc_2_title to R.string.reminder_dc_2_body,
        R.string.reminder_dc_3_title to R.string.reminder_dc_3_body,
        R.string.reminder_dc_4_title to R.string.reminder_dc_4_body,
        R.string.reminder_dc_5_title to R.string.reminder_dc_5_body)
}[index]
