package com.lucafilippi.panelpath

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lucafilippi.panelpath.data.ComicProvider
import com.lucafilippi.panelpath.data.GoalPeriod
import com.lucafilippi.panelpath.data.LibraryFilter
import com.lucafilippi.panelpath.data.LibrarySort
import com.lucafilippi.panelpath.data.MetadataProgress
import com.lucafilippi.panelpath.data.PanelBackup
import com.lucafilippi.panelpath.data.ReadingRange
import com.lucafilippi.panelpath.data.ReadingStatus
import com.lucafilippi.panelpath.data.SourceType
import com.lucafilippi.panelpath.data.validTitle
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun ReadingStatus.label() = stringResource(when (this) {
    ReadingStatus.WANT_TO_READ -> R.string.want_to_read
    ReadingStatus.READING -> R.string.in_reading
    ReadingStatus.COMPLETED -> R.string.ui_completed
})

internal fun LibraryFilter.displayName(strings: Resources) = strings.getString(when (this) {
    LibraryFilter.ALL -> R.string.ui_all
    LibraryFilter.NOT_STARTED -> R.string.ui_not_started
    LibraryFilter.READING -> R.string.in_reading
    LibraryFilter.COMPLETED -> R.string.ui_completed
    LibraryFilter.FAVORITES -> R.string.favorites
})

internal fun LibrarySort.displayName(strings: Resources) = strings.getString(when (this) {
    LibrarySort.TITLE_ASC -> R.string.title_asc
    LibrarySort.TITLE_DESC -> R.string.title_desc
    LibrarySort.RECENTLY_ADDED -> R.string.recently_added
    LibrarySort.RECENTLY_READ -> R.string.recently_read
    LibrarySort.PROGRESS -> R.string.sort_progress
    LibrarySort.HIGHEST_RATED -> R.string.ui_highest_rated
})

internal fun ReadingRange.displayName(strings: Resources) = strings.getString(when (this) {
    ReadingRange.TODAY -> R.string.ui_today
    ReadingRange.SEVEN -> R.string.range_last_7
    ReadingRange.THIRTY -> R.string.range_last_30
    ReadingRange.MONTH -> R.string.ui_this_month
    ReadingRange.PREVIOUS_MONTH -> R.string.range_last_month
    ReadingRange.NINETY -> R.string.range_last_90
    ReadingRange.YEAR -> R.string.ui_this_year
    ReadingRange.ALL -> R.string.range_all
    ReadingRange.CUSTOM -> R.string.range_custom
})

internal fun goalPeriodLabel(value: String, strings: Resources) = strings.getString(when (GoalPeriod.valueOf(value)) {
    GoalPeriod.DAILY -> R.string.ui_daily
    GoalPeriod.WEEKLY -> R.string.ui_weekly
    GoalPeriod.MONTHLY -> R.string.ui_monthly
    GoalPeriod.YEARLY -> R.string.ui_yearly
    GoalPeriod.LIFETIME -> R.string.goal_lifetime
})

internal fun SourceType.displayName(strings: Resources) =
    ComicProvider.entries.firstOrNull { it.source == this }?.label ?: strings.getString(R.string.source_manual)

internal fun bulkActions(strings: Resources) = listOf("Read", "Unread", "Queue", "Remove")
    .map { it to bulkActionLabel(it, strings) }

internal fun bulkActionLabel(action: String, strings: Resources) = strings.getString(when (action) {
    "Read" -> R.string.ui_mark_read
    "Unread" -> R.string.ui_mark_unread
    "Reading" -> R.string.in_reading
    "Queue" -> R.string.action_queue
    "Remove" -> R.string.ui_remove
    else -> error("Unknown reading action")
})

internal fun String?.displayIssueTitle(strings: Resources) =
    validTitle() ?: strings.getString(R.string.issue_title_unavailable)

internal fun String?.displaySeriesTitle(strings: Resources) =
    validTitle() ?: strings.getString(R.string.series_title_unavailable)

internal fun PanelBackup.displaySummary(strings: Resources) = strings.getString(
    R.string.backup_summary, issues.size, series.size, sagas.size, events.size, goals.size
)

internal fun MetadataProgress.displaySummary(strings: Resources) =
    strings.getString(R.string.repair_summary, checked, total, repaired, unresolved) +
        (warning?.let { "\n$it" } ?: "")

internal fun Double.display(strings: Resources) = NumberFormat.getNumberInstance(strings.configuration.locales[0]).apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(this)

internal fun LocalDate.displayDate(strings: Resources): String =
    format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(strings.configuration.locales[0]))

internal fun String.displayDate(strings: Resources): String = runCatching {
    when (length) {
        7 -> YearMonth.parse(this).format(DateTimeFormatter.ofPattern("MMM uuuu", strings.configuration.locales[0]))
        else -> LocalDate.parse(this).displayDate(strings)
    }
}.getOrDefault(this)

internal fun backupDate(value: String, strings: Resources) = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(strings.configuration.locales[0])
    )
}.getOrNull()
