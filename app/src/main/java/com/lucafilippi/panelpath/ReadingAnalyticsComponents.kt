@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.util.UUID


@Composable internal fun AnalyticsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface),
        shape = PanelShape.card,
        border = BorderStroke(1.dp, PanelPalette.border)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable internal fun FeaturedMetric(
    label: String,
    value: String,
    detail: String? = null
) {
    EditorialPanel {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = PanelPalette.accent)
            Text(value, style = MaterialTheme.typography.displaySmall, color = PanelPalette.ink)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted) }
        }
    }
}

@Composable internal fun AnalyticsMetrics(values: List<Pair<String, String>>) {
    val fontScale = LocalDensity.current.fontScale
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360
    val columns = if (fontScale >= 1.5f || (narrow && fontScale >= 1.25f)) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        values.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (name, value) ->
                    Card(
                        Modifier.weight(1f).fillMaxHeight(),
                        shape = PanelShape.card,
                        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface),
                        border = BorderStroke(1.dp, PanelPalette.border)
                    ) {
                        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween) {
                            Text(name, style = MaterialTheme.typography.labelMedium, color = PanelPalette.muted)
                            val style = when {
                                !value.any(Char::isDigit) -> MaterialTheme.typography.titleMedium
                                value.length > 9 -> MaterialTheme.typography.titleLarge
                                value.length > 5 || narrow || fontScale > 1.15f -> compactMetricType
                                else -> metricType
                            }
                            Text(value, Modifier.padding(top = 4.dp), color = PanelPalette.ink, style = style)
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun AnalyticsBar(label: String, value: String, fraction: Float, tint: Color = PanelPalette.brand) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = PanelPalette.muted)
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
        PanelProgress(fraction, Modifier.fillMaxWidth(), tint)
    }
}
@Composable internal fun <T> AnalyticsChoice(label: String, selected: T, options: List<T>, name: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, shape = PanelShape.control) {
            Text("$label: ${name(selected)}", color = PanelPalette.ink)
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 320.dp),
            containerColor = PanelPalette.raised) {
            options.forEach { option ->
                DropdownMenuItem(text = {
                    Text(name(option), color = if (option == selected) PanelPalette.accent else PanelPalette.ink,
                        fontWeight = if (option == selected) FontWeight.SemiBold else FontWeight.Normal)
                }, onClick = { expanded = false; onSelect(option) })
            }
        }
    }
}

/** Shared, lazy, accessible chart. Tap each bar/line point for real underlying events. */
@Composable internal fun ReadingChart(title: String, points: List<ReadingPoint>, line: Boolean = false, onSelect: (ReadingPoint) -> Unit) {
    val strings = LocalContext.current.resources
    AnalyticsCard(title) {
        val max = points.maxOfOrNull { it.value }?.coerceAtLeast(1.0) ?: 1.0
        Text(strings.getString(R.string.ui_scale_0_tap_for_details, max.display(strings)), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
        if (points.isEmpty()) Text(strings.getString(R.string.ui_no_data_for_this_period))
        val state = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val minPointWidth = 90.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        LaunchedEffect(title, points.lastOrNull()?.date) { if (points.isNotEmpty()) state.scrollToItem((points.lastIndex - 2).coerceAtLeast(0)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = points.isNotEmpty(), onClick = { scope.launch { state.scrollToItem(0) } }) { Text(strings.getString(R.string.ui_start)) }
            TextButton(enabled = points.isNotEmpty(), onClick = { scope.launch { state.scrollToItem((points.lastIndex - 2).coerceAtLeast(0)) } }) { Text(strings.getString(R.string.ui_most_recent_23ea5)) }
        }
        if (points.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().clip(PanelShape.control).background(PanelPalette.background)) {
            val pointWidth = maxOf(minPointWidth, maxWidth / points.size)
            LazyRow(state = state, modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(points, key = { _, point -> point.date.toString() }) { index, point ->
                    Column(Modifier.width(pointWidth).clickable { onSelect(point) }
                        .semantics { contentDescription = strings.getString(R.string.ui_readings_view_details, point.date.displayDate(strings), point.value.display(strings)) },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(point.value.display(strings), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 8.dp))
                        ChartMark(
                            fraction = (point.value / max).toFloat(),
                            previous = if (line) points.getOrNull(index - 1)?.let { (it.value / max).toFloat() } else null,
                            next = if (line) points.getOrNull(index + 1)?.let { (it.value / max).toFloat() } else null,
                            line = line
                        )
                        Text(point.date.displayDate(strings), style = MaterialTheme.typography.labelMedium, color = PanelPalette.muted,
                            modifier = Modifier.padding(horizontal = 3.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable internal fun ChartMark(
    fraction: Float,
    previous: Float? = null,
    next: Float? = null,
    line: Boolean = false,
    tint: Color = PanelPalette.accent
) {
    val palette = PanelPalette
    Canvas(Modifier.fillMaxWidth().height(114.dp)) {
        val inset = 6.dp.toPx()
        val bottom = size.height - inset
        val plotHeight = bottom - inset
        fun y(value: Float) = bottom - value.coerceIn(0f, 1f) * plotHeight
        for (tick in 0..4) {
            val gridY = y(tick / 4f)
            drawLine(if (tick == 0) palette.track else palette.border, Offset(0f, gridY),
                Offset(size.width, gridY), if (tick == 0) 1.dp.toPx() else .5.dp.toPx())
        }
        val center = Offset(size.width / 2, y(fraction))
        if (line) {
            previous?.let { drawLine(tint, Offset(0f, (y(it) + center.y) / 2), center, 2.dp.toPx(), StrokeCap.Round) }
            next?.let { drawLine(tint, center, Offset(size.width, (y(it) + center.y) / 2), 2.dp.toPx(), StrokeCap.Round) }
            drawCircle(tint, 4.dp.toPx(), center)
            drawCircle(palette.background, 2.dp.toPx(), center)
        } else if (center.y < bottom) {
            val barWidth = minOf(26.dp.toPx(), size.width / 2)
            drawRoundRect(
                color = tint,
                topLeft = Offset(center.x - barWidth / 2, center.y),
                size = Size(barWidth, bottom - center.y),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
        }
    }
}

@Composable internal fun ReadingEventEditor(vm: PanelViewModel, issues: List<SavedIssue>, events: List<ReadingEvent>,
    editing: ReadingEvent? = null, fixedIssue: SavedIssue? = null, onDismiss: () -> Unit) {
    val strings = LocalContext.current.resources
    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateMapOf<String, Boolean>().apply { fixedIssue?.let { put(it.id, true) } } }
    var dateText by remember { mutableStateOf(editing?.readDate ?: LocalDate.now().toString()) }
    var timeText by remember { mutableStateOf(editing?.readTime ?: if (editing == null) LocalTime.now().withNano(0).toString() else "") }
    var submitting by remember { mutableStateOf(false) }
    var changedTimestamp by remember { mutableStateOf(false) }
    val request = remember { UUID.randomUUID().toString() }
    val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
    val time = if (timeText.isBlank()) null else runCatching { LocalTime.parse(timeText) }.getOrNull()
    val valid = date != null && !date.isAfter(LocalDate.now()) && (timeText.isBlank() || time != null) &&
        (date != LocalDate.now() || time == null || !time.isAfter(LocalTime.now()))
    AlertDialog(onDismissRequest = { if (!submitting) onDismiss() }, title = { Text(if (editing == null) strings.getString(R.string.ui_log_reading) else strings.getString(R.string.ui_edit_reading)) },
        text = { Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing != null) Text(issues.find { it.id == editing.issueId.localReadingId() }?.title ?: strings.getString(R.string.ui_comic))
            else if (fixedIssue != null) Text(fixedIssue.title)
            else {
                OutlinedTextField(query, { query = it }, label = { Text(strings.getString(R.string.ui_search_local_comics)) }, singleLine = true)
                val matches = remember(query, issues) { issues.filter { (it.title + " " + it.series + " " + it.number).searchKey().contains(query.searchKey()) } }
                LazyColumn(Modifier.height(180.dp)) {
                    items(matches, key = { it.id }) { issue ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(selected[issue.id] == true, { selected[issue.id] = it })
                            Text("${issue.series.ifBlank { issue.title }} #${issue.number}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(strings.getString(R.string.ui_selected, selected.count { it.value }))
            }
            OutlinedTextField(dateText, { changedTimestamp = true; dateText = it; if (editing == null) timeText = "" }, label = { Text(strings.getString(R.string.ui_date_yyyy_mm_dd)) }, singleLine = true, isError = date == null || date.isAfter(LocalDate.now()))
            OutlinedTextField(timeText, { changedTimestamp = true; timeText = it }, label = { Text(strings.getString(R.string.ui_time_optional)) }, placeholder = { Text("HH:mm:ss") }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = timeText.isNotBlank() && time == null)
            Text(strings.getString(R.string.ui_you_can_leave_the_time_blank_for_past_dates_the_comic_s_hist), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            if (!valid) Text(strings.getString(R.string.ui_enter_a_valid_date_and_time_up_to_now), color = MaterialTheme.colorScheme.error)
            if (fixedIssue != null) Text(if (events.any { it.issueId == fixedIssue.id }) strings.getString(R.string.ui_new_reread) else strings.getString(R.string.ui_first_read))
        } },
        confirmButton = { TextButton(enabled = valid && !submitting && (editing != null || selected.any { it.value }), onClick = {
            submitting = true
            if (editing != null) vm.editReading(editing.id, date!!, time) { submitting = false; onDismiss() }
            else vm.recordReadings(selected.filterValues { it }.keys.toList(), date!!, time, request,
                completedNow = !changedTimestamp) { submitting = false; onDismiss() }
        }) { Text(strings.getString(R.string.ui_save)) } }, dismissButton = { TextButton(enabled = !submitting, onClick = onDismiss) { Text(strings.getString(R.string.ui_cancel)) } })
}

@Composable internal fun ReadingEventList(vm: PanelViewModel, events: List<ReadingEvent>, issues: Map<String, SavedIssue>, onIssue: (String) -> Unit) {
    val strings = LocalContext.current.resources
    var editing by remember { mutableStateOf<ReadingEvent?>(null) }
    var deleting by remember { mutableStateOf<ReadingEvent?>(null) }
    editing?.let { event -> ReadingEventEditor(vm, listOfNotNull(issues[event.issueId]), events, editing = event, onDismiss = { editing = null }) }
    deleting?.let { event -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text(strings.getString(R.string.ui_delete_reading_entry)) },
        text = { Text(strings.getString(R.string.ui_reading_statistics_and_progress_will_be_recalculated_the_com)) },
        confirmButton = { TextButton(onClick = { vm.deleteReading(event.id); deleting = null }) { Text(strings.getString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text(strings.getString(R.string.ui_cancel)) } }) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(events, key = { it.id }) { event ->
            val home = event.id.readingUniverse()
            val issue = issues[event.issueId]
            Column {
                if (issue != null) IssueCard(issue.title, issue.series, issue.number, issue.image,
                    "${home.label} · ${(event.readDate ?: event.readMonth)?.displayDate(strings) ?: strings.getString(R.string.ui_unknown_date)} ${event.readTime.orEmpty()} · ${if (event.reread) strings.getString(R.string.ui_reread) else strings.getString(R.string.ui_first_read)}",
                    physical = issue.isInPhysicalCollection) { if (home == vm.universe) onIssue(issue.id) else editing = event }
                FlowRow {
                    TextButton(onClick = { editing = event }) { Text(if (event.readDate == null) strings.getString(R.string.ui_add_date) else strings.getString(R.string.ui_edit_date)) }
                    TextButton(onClick = { deleting = event }) { Text(strings.getString(R.string.ui_delete_entry)) }
                }
            }
        }
    }
}
