package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.util.UUID

internal fun Double.display() = String.format(java.util.Locale.getDefault(), "%.1f", this)

@Composable internal fun AnalyticsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
@Composable internal fun AnalyticsMetrics(values: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        values.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (name, value) ->
                    Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(value, color = PanelPalette.accent, style = MaterialTheme.typography.titleLarge)
                            Text(name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
@Composable internal fun <T> AnalyticsChoice(label: String, selected: T, options: List<T>, name: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("$label: ${name(selected)}") }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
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
        LaunchedEffect(title, points.lastOrNull()?.date) { if (points.isNotEmpty()) state.scrollToItem((points.lastIndex - 2).coerceAtLeast(0)) }
        Row {
            TextButton(enabled = points.isNotEmpty(), onClick = { scope.launch { state.scrollToItem(0) } }) { Text("Início") }
            TextButton(enabled = points.isNotEmpty(), onClick = { scope.launch { state.scrollToItem((points.lastIndex - 2).coerceAtLeast(0)) } }) { Text("Mais recentes") }
        }
        LazyRow(state = state) {
            itemsIndexed(points, key = { _, point -> point.date.toString() }) { index, point ->
                Column(Modifier.width(90.dp).clickable { onSelect(point) }
                    .semantics { contentDescription = "${point.date}: ${point.value.display()} leituras. Ver detalhes" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(point.value.display(), style = MaterialTheme.typography.labelSmall)
                    if (line) {
                        val previous = points.getOrNull(index - 1)?.value ?: point.value
                        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
                            val y = size.height * (1 - point.value / max).toFloat()
                            drawLine(PanelPalette.accent, Offset(0f, size.height * (1 - previous / max).toFloat()), Offset(size.width, y), 3.dp.toPx())
                            drawCircle(PanelPalette.accent, 4.dp.toPx(), Offset(size.width - 5.dp.toPx(), y))
                        }
                    } else Box(Modifier.height(100.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(32.dp).height((point.value / max * 100).dp).background(PanelPalette.accent, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                    }
                    Text(point.date.toString(), style = MaterialTheme.typography.labelSmall)
                }
            }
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
        confirmButton = { TextButton(onClick = { vm.deleteReading(event.id); deleting = null }) { Text("Excluir") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(events, key = { it.id }) { event ->
            val issue = issues[event.issueId]
            Column {
                if (issue != null) IssueCard(issue.title, issue.series, issue.number, issue.image,
                    "${event.readDate ?: event.readMonth ?: "Data desconhecida"} ${event.readTime.orEmpty()} · ${if (event.reread) "Releitura" else "Primeira leitura"}") { onIssue(issue.id) }
                Row {
                    TextButton(onClick = { editing = event }) { Text(if (event.readDate == null) "Completar data" else "Editar data") }
                    TextButton(onClick = { deleting = event }) { Text("Excluir registro") }
                }
            }
        }
    }
}
