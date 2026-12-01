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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.util.UUID

internal fun Double.display() = String.format(java.util.Locale.getDefault(), "%.1f", this)

@Composable internal fun AnalyticsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface),
        shape = PanelShape.card,
        border = BorderStroke(1.dp, PanelPalette.border)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = PanelPalette.accent)
            Text(value, style = MaterialTheme.typography.displaySmall, color = PanelPalette.ink)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted) }
        }
    }
}

@Composable internal fun AnalyticsMetrics(values: List<Pair<String, String>>) {
    val columns = if (LocalDensity.current.fontScale >= 1.6f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        values.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (name, value) ->
                    Card(
                        Modifier.weight(1f).fillMaxHeight(),
                        colors = CardDefaults.cardColors(containerColor = PanelPalette.raised),
                        border = BorderStroke(1.dp, PanelPalette.border)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(name, style = MaterialTheme.typography.labelMedium, color = PanelPalette.muted)
                            Text(value, color = PanelPalette.ink,
                                style = if (value.any(Char::isDigit)) metricType else MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable internal fun AnalyticsBar(label: String, value: String, fraction: Float, tint: Color = PanelPalette.brand) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = PanelPalette.muted)
            Text(value, style = MaterialTheme.typography.labelLarge)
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
            options.forEach { option -> DropdownMenuItem(text = { Text(name(option)) }, onClick = { expanded = false; onSelect(option) }) }
        }
    }
}

/** Shared, lazy, accessible chart. Tap each bar/line point for real underlying events. */
@Composable internal fun ReadingChart(title: String, points: List<ReadingPoint>, line: Boolean = false, onSelect: (ReadingPoint) -> Unit) {
    AnalyticsCard(title) {
        val max = points.maxOfOrNull { it.value }?.coerceAtLeast(1.0) ?: 1.0
        Text("Escala: 0–${max.display()} · toque para detalhes", color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
        if (points.isEmpty()) Text("Sem dados neste período.")
        val state = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val minPointWidth = 90.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        LaunchedEffect(title, points.lastOrNull()?.date) { if (points.isNotEmpty()) state.scrollToItem((points.lastIndex - 2).coerceAtLeast(0)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = points.isNotEmpty(), onClick = { scope.launch { state.scrollToItem(0) } }) { Text("Início") }
            TextButton(enabled = points.isNotEmpty(), onClick = { scope.launch { state.scrollToItem((points.lastIndex - 2).coerceAtLeast(0)) } }) { Text("Mais recentes") }
        }
        if (points.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().clip(PanelShape.control).background(PanelPalette.background)) {
            val pointWidth = maxOf(minPointWidth, maxWidth / points.size)
            LazyRow(state = state, modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(points, key = { _, point -> point.date.toString() }) { index, point ->
                    Column(Modifier.width(pointWidth).clickable { onSelect(point) }
                        .semantics { contentDescription = "${point.date}: ${point.value.display()} leituras. Ver detalhes" },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(point.value.display(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 7.dp))
                        ChartMark(
                            fraction = (point.value / max).toFloat(),
                            previous = if (line) points.getOrNull(index - 1)?.let { (it.value / max).toFloat() } else null,
                            next = if (line) points.getOrNull(index + 1)?.let { (it.value / max).toFloat() } else null,
                            line = line
                        )
                        Text(point.date.toString(), style = MaterialTheme.typography.labelSmall, color = PanelPalette.muted,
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
    Canvas(Modifier.fillMaxWidth().height(114.dp)) {
        val inset = 6.dp.toPx()
        val bottom = size.height - inset
        val plotHeight = bottom - inset
        fun y(value: Float) = bottom - value.coerceIn(0f, 1f) * plotHeight
        for (tick in 0..4) {
            val gridY = y(tick / 4f)
            drawLine(PanelPalette.border, Offset(0f, gridY), Offset(size.width, gridY), 1.dp.toPx())
        }
        val center = Offset(size.width / 2, y(fraction))
        if (line) {
            previous?.let { drawLine(tint, Offset(0f, (y(it) + center.y) / 2), center, 2.dp.toPx(), StrokeCap.Round) }
            next?.let { drawLine(tint, center, Offset(size.width, (y(it) + center.y) / 2), 2.dp.toPx(), StrokeCap.Round) }
            drawCircle(PanelPalette.ink, 3.dp.toPx(), center)
        } else if (center.y < bottom) {
            val barWidth = minOf(26.dp.toPx(), size.width / 2)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(tint, tint.copy(alpha = .38f)), center.y, bottom),
                topLeft = Offset(center.x - barWidth / 2, center.y),
                size = Size(barWidth, bottom - center.y),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
        }
    }
}

@Composable internal fun ReadingEventEditor(vm: PanelViewModel, issues: List<SavedIssue>, events: List<ReadingEvent>,
    editing: ReadingEvent? = null, fixedIssue: SavedIssue? = null, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateMapOf<String, Boolean>().apply { fixedIssue?.let { put(it.id, true) } } }
    var dateText by remember { mutableStateOf(editing?.readDate ?: LocalDate.now().toString()) }
    var timeText by remember { mutableStateOf(editing?.readTime ?: if (editing == null) LocalTime.now().withNano(0).toString() else "") }
    var submitting by remember { mutableStateOf(false) }
    val request = remember { UUID.randomUUID().toString() }
    val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
    val time = if (timeText.isBlank()) null else runCatching { LocalTime.parse(timeText) }.getOrNull()
    val valid = date != null && !date.isAfter(LocalDate.now()) && (timeText.isBlank() || time != null) &&
        (date != LocalDate.now() || time == null || !time.isAfter(LocalTime.now()))
    AlertDialog(onDismissRequest = { if (!submitting) onDismiss() }, title = { Text(if (editing == null) "Registrar leitura" else "Editar leitura") },
        text = { Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing != null) Text(issues.find { it.id == editing.issueId }?.title ?: "Quadrinho")
            else if (fixedIssue != null) Text(fixedIssue.title)
            else {
                OutlinedTextField(query, { query = it }, label = { Text("Buscar quadrinhos locais") }, singleLine = true)
                val matches = remember(query, issues) { issues.filter { (it.title + " " + it.series + " " + it.number).searchKey().contains(query.searchKey()) } }
                LazyColumn(Modifier.height(180.dp)) {
                    items(matches, key = { it.id }) { issue ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(selected[issue.id] == true, { selected[issue.id] = it })
                            Text("${issue.series.ifBlank { issue.title }} #${issue.number}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("${selected.count { it.value }} selecionados")
            }
            OutlinedTextField(dateText, { dateText = it; if (editing == null) timeText = "" }, label = { Text("Data (AAAA-MM-DD)") }, singleLine = true, isError = date == null || date.isAfter(LocalDate.now()))
            OutlinedTextField(timeText, { timeText = it }, label = { Text("Horário opcional") }, placeholder = { Text("HH:mm:ss") }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = timeText.isNotBlank() && time == null)
            Text("Datas retroativas podem ficar sem horário. Primeira leitura/releitura é calculada pelo histórico do quadrinho.", color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            if (!valid) Text("Informe uma data e horário válidos, sem incluir o futuro.", color = MaterialTheme.colorScheme.error)
            if (fixedIssue != null) Text(if (events.any { it.issueId == fixedIssue.id }) "Nova releitura" else "Primeira leitura")
        } },
        confirmButton = { TextButton(enabled = valid && !submitting && (editing != null || selected.any { it.value }), onClick = {
            submitting = true
            if (editing != null) vm.editReading(editing.id, date!!, time) { submitting = false; onDismiss() }
            else vm.recordReadings(selected.filterValues { it }.keys.toList(), date!!, time, request) { submitting = false; onDismiss() }
        }) { Text("Salvar") } }, dismissButton = { TextButton(enabled = !submitting, onClick = onDismiss) { Text("Cancelar") } })
}

@Composable internal fun ReadingEventList(vm: PanelViewModel, events: List<ReadingEvent>, issues: Map<String, SavedIssue>, onIssue: (String) -> Unit) {
    var editing by remember { mutableStateOf<ReadingEvent?>(null) }
    var deleting by remember { mutableStateOf<ReadingEvent?>(null) }
    editing?.let { event -> ReadingEventEditor(vm, issues.values.toList(), events, editing = event, onDismiss = { editing = null }) }
    deleting?.let { event -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Excluir registro de leitura?") },
        text = { Text("As estatísticas e o progresso do quadrinho serão recalculados. O quadrinho continuará na biblioteca.") },
        confirmButton = { TextButton(onClick = { vm.deleteReading(event.id); deleting = null }) { Text("Excluir", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(events, key = { it.id }) { event ->
            val issue = issues[event.issueId]
            Column {
                if (issue != null) IssueCard(issue.title, issue.series, issue.number, issue.image,
                    "${event.readDate ?: event.readMonth ?: "Data desconhecida"} ${event.readTime.orEmpty()} · ${if (event.reread) "Releitura" else "Primeira leitura"}") { onIssue(issue.id) }
                FlowRow {
                    TextButton(onClick = { editing = event }) { Text(if (event.readDate == null) "Completar data" else "Editar data") }
                    TextButton(onClick = { deleting = event }) { Text("Excluir registro") }
                }
            }
        }
    }
}
