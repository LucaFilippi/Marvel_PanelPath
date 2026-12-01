@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.launch
import java.time.*
import java.time.temporal.ChronoUnit

@Composable internal fun DashboardScreen(vm: PanelViewModel, onSeries: (Int) -> Unit, onIssue: (String) -> Unit, onSettings: () -> Unit) {
    var ratings by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            listOf("Leituras", "Coleção").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = ratings == (index == 1),
                    onClick = { ratings = index == 1 },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    label = { Text(label) }
                )
            }
        }
        if (ratings) CollectionDashboardScreen(vm, onSeries, onIssue, onSettings)
        else ReadingAnalyticsScreen(vm, onIssue, onSettings)
    }
}

@Composable internal fun ReadingAnalyticsScreen(vm: PanelViewModel, onIssue: (String) -> Unit, onSettings: () -> Unit, initialTab: Int = 0) {
    val issues by vm.issues.collectAsStateWithLifecycle()
    val events by vm.readingEvents.collectAsStateWithLifecycle()
    val goals by vm.readingGoals.collectAsStateWithLifecycle()
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val entries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) { while (true) { today = LocalDate.now(); kotlinx.coroutines.delay(60_000) } }
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var range by rememberSaveable { mutableStateOf(ReadingRange.ALL.name) }
    var startText by rememberSaveable { mutableStateOf(today.minusDays(29).toString()) }
    var endText by rememberSaveable { mutableStateOf(today.toString()) }
    var seriesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sagaId by rememberSaveable { mutableStateOf<String?>(null) }
    var publisher by rememberSaveable { mutableStateOf<String?>(null) }
    var reread by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var addReading by remember { mutableStateOf(false) }
    var detailWindow by remember { mutableStateOf<ReadingWindow?>(null) }
    var oldestFirst by rememberSaveable { mutableStateOf(false) }
    val catalogIssues = remember(issues, series) {
        val parents = series.associateBy { it.metronId }
        issues.map { issue -> val parent = parents[issue.metronSeriesId]; issue.copy(publisher = issue.publisher ?: parent?.publisher, series = issue.series.ifBlank { parent?.title.orEmpty() }) }
    }
    val byId = remember(catalogIssues) { catalogIssues.associateBy { it.id } }
    val sagaIssueIds = remember(sagaId, entries, tracked) { sagaId?.let { id -> sagaOrderedIssueIds(entries.filter { it.sagaId == id }, tracked).toSet() } }
    val metadataEvents = remember(events, catalogIssues, seriesKey, sagaIssueIds, publisher, reread) {
        val selection = ReadingSelection(seriesKey, sagaIssueIds, publisher, reread)
        events.filter { selection.matches(it, byId[it.issueId]) }
    }
    val custom = runCatching { ReadingWindow(LocalDate.parse(startText), LocalDate.parse(endText)).also { require(!it.end.isAfter(today)) } }.getOrNull()
    val invalidCustom = range == ReadingRange.CUSTOM.name && custom == null
    val window = remember(range, custom, metadataEvents, today) { readingWindow(ReadingRange.valueOf(range), today, metadataEvents.mapNotNull { it.date() }.minOrNull(), custom) }
    val data = remember(metadataEvents, window, today, range) { calculateReadingMetrics(metadataEvents, window, today, range == ReadingRange.ALL.name) }
    val seriesOptions = remember(catalogIssues, series) { catalogIssues.distinctBy(::seriesIdentity).sortedBy { it.series }.map { issue ->
        val year = series.find { it.metronId == issue.metronSeriesId }?.year ?: issue.year
        seriesIdentity(issue) to "${issue.series.ifBlank { issue.title }}${year?.let { " ($it)" }.orEmpty()}${issue.publisher?.let { " · $it" }.orEmpty()}"
    } }
    if (addReading) ReadingEventEditor(vm, issues, events, onDismiss = { addReading = false })
    detailWindow?.let { detail ->
        val matches = data.events.filter { it.date()?.let { date -> date in detail } == true }
        AlertDialog(onDismissRequest = { detailWindow = null }, title = { Text("${detail.start} — ${detail.end}") },
            text = { Column { Text("${matches.size} leituras · ${matches.map { it.issueId }.toSet().size} quadrinhos únicos")
                ReadingEventList(vm, matches, byId, onIssue) } },
            confirmButton = { TextButton(onClick = { detailWindow = null }) { Text("Fechar") } })
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PanelHeader("Reading Analytics", "", onSettings)
        ReadingTabs(tab) { tab = it }
        var filters by rememberSaveable { mutableStateOf(false) }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filters, onClick = {
                    filters = !filters
                    if (filters) scope.launch { listState.scrollToItem(0) }
                },
                label = { Text("Filtros · ${ReadingRange.valueOf(range).label}") },
                leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Button(onClick = { addReading = true }, colors = panelActionColors()) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Registrar leitura")
            }
        }
        LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
            if (filters) item(key = "filters") {
                AnalyticsCard("Filtros de leitura") {
                    AnalyticsChoice("Período", range, ReadingRange.values().map { it.name }, { ReadingRange.valueOf(it).label }) { range = it }
                    if (range == ReadingRange.CUSTOM.name) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedTextField(startText, { startText = it }, label = { Text("Início") }, placeholder = { Text("AAAA-MM-DD") }, modifier = Modifier.widthIn(max = 154.dp), isError = custom == null, singleLine = true)
                            OutlinedTextField(endText, { endText = it }, label = { Text("Fim") }, placeholder = { Text("AAAA-MM-DD") }, modifier = Modifier.widthIn(max = 154.dp), isError = custom == null, singleLine = true)
                        }
                    }
                    AnalyticsChoice("Série", seriesKey, listOf(null) + seriesOptions.map { it.first }, { key -> seriesOptions.find { it.first == key }?.second ?: "Todas" }) { seriesKey = it }
                    AnalyticsChoice("Saga", sagaId, listOf(null) + sagas.map { it.id }, { id -> sagas.find { it.id == id }?.name ?: "Todas" }) { sagaId = it }
                    AnalyticsChoice("Editora", publisher, listOf(null) + catalogIssues.mapNotNull { it.publisher }.distinct().sorted(), { it ?: "Todas" }) { publisher = it }
                    AnalyticsChoice("Tipo", reread, listOf(null, false, true), { if (it == null) "Todas" else if (it) "Releituras" else "Primeiras leituras" }) { reread = it }
                    TextButton(onClick = { range = ReadingRange.ALL.name; seriesKey = null; sagaId = null; publisher = null; reread = null }) { Text("Limpar filtros") }
                }
            }
            if (invalidCustom) {
                item {
                    Text("Intervalo inválido. Use datas completas, em ordem e sem dias futuros.",
                        color = MaterialTheme.colorScheme.error)
                }
                return@LazyColumn
            }
            item(key = "summary") {
                if (tab == 0) FeaturedMetric("Total no filtro", data.total.toString(), "${window.start} — ${window.end}")
                else Text("${window.start} — ${window.end} · ${data.total} leituras", color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (data.total == 0) item { AnalyticsCard("Seu ritmo começa com uma leitura") { Text("Nenhum registro corresponde aos filtros. Registre uma leitura ou ajuste o período.") } }
            if (data.unknownDates > 0) item { Text("${data.unknownDates} registros sem dia exato contam no total, mas não em médias, gráficos diários ou sequências. Complete as datas em Activity.", color = PanelPalette.muted) }
            when (tab) {
                0 -> {
                    item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Indicadores")
                        val week = ReadingWindow(weekStart(today), today)
                        AnalyticsMetrics(listOf(
                            "Hoje" to data.countIn(ReadingWindow(today, today)).toString(), "Ontem" to data.countIn(ReadingWindow(today.minusDays(1), today.minusDays(1))).toString(),
                            "Nesta semana" to data.countIn(week).toString(), "Neste mês" to data.countIn(ReadingWindow(today.withDayOfMonth(1), today)).toString(),
                            "Neste ano" to data.countIn(ReadingWindow(today.withDayOfYear(1), today)).toString(),
                            "Quadrinhos únicos" to data.unique.toString(), "Média diária" to data.dailyAverage.display(),
                            "Média semanal¹" to data.weeklyAverage.display(), "Média mensal¹" to data.monthlyAverage.display(),
                            "Dias ativos" to data.activeDays.toString(), "Dias sem leitura" to data.inactiveDays.toString(),
                            "Recorde diário" to (data.daily.maxOfOrNull { it.value } ?: 0.0).display(),
                            "Recorde semanal" to (data.weekly.maxOfOrNull { it.value } ?: 0.0).display(),
                            "Recorde mensal" to (data.monthly.maxOfOrNull { it.value } ?: 0.0).display(),
                            "Crescimento vs. anterior" to (data.comparison.percent?.let { "${it.display()}%" } ?: "Sem base anterior")))
                        Text("¹ Médias normalizadas: diária × 7 e × 30,44. Recordes respeitam o filtro; semanas/meses nas bordas podem ser parciais.", style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
                    }
                    }
                    item { ReadingPeriodComparison(metadataEvents, window, today) }
                    item { ReadingRankings(data, byId, series, metadataEvents) }
                }
                1 -> {
                    item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { ActivityCharts(data) { detailWindow = it } } }
                    item { ReadingHeatmap(data, today) { detailWindow = ReadingWindow(it, it) } }
                    item { AnalyticsCard("Histórico completo no filtro") {
                        TextButton(onClick = { oldestFirst = !oldestFirst }) { Text(if (oldestFirst) "Mais antigos primeiro" else "Mais recentes primeiro") }
                        val ordered = remember(data.events, oldestFirst) {
                            data.events.sortedWith(compareBy<ReadingEvent> { it.readDate == null }.thenComparator { a, b ->
                                if (oldestFirst) compareValues(a.readDate, b.readDate) else compareValues(b.readDate, a.readDate)
                            }.thenBy { if (oldestFirst) it.readTime ?: "" else "" }.thenByDescending { if (oldestFirst) "" else it.readTime ?: "" })
                        }
                        ReadingEventList(vm, ordered, byId, onIssue)
                    } }
                }
                2 -> {
                    item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { ReadingHabits(data, today) } }
                }
                3 -> item { ReadingGoalsPanel(vm, goals, data, today) }
                4 -> item { ReadingForecast(data, today, catalogIssues, series, sagas, entries, tracked, seriesKey, sagaIssueIds, publisher) }
            }
        }
    }
}

@Composable private fun ReadingTabs(selectedTab: Int, onSelect: (Int) -> Unit) {
    val tabs: @Composable () -> Unit = {
        listOf("Overview", "Activity", "Habits", "Goals", "Forecast").forEachIndexed { index, name ->
            Tab(selected = selectedTab == index, onClick = { onSelect(index) },
                modifier = Modifier.heightIn(min = 48.dp),
                selectedContentColor = PanelPalette.ink, unselectedContentColor = PanelPalette.muted) {
                Text(name, Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(PanelShape.control)) {
        val divider: @Composable () -> Unit = { HorizontalDivider(color = PanelPalette.border) }
        if (maxWidth >= 360.dp && LocalDensity.current.fontScale <= 1.15f) {
            TabRow(selectedTab, containerColor = PanelPalette.surface, contentColor = PanelPalette.accent,
                divider = divider, tabs = tabs)
        } else {
            ScrollableTabRow(selectedTab, edgePadding = 0.dp, containerColor = PanelPalette.surface,
                contentColor = PanelPalette.accent, divider = divider, tabs = tabs)
        }
    }
}

@Composable private fun ActivityCharts(data: ReadingMetrics, onSelect: (ReadingWindow) -> Unit) {
    var mode by rememberSaveable { mutableStateOf("Diária") }
    AnalyticsChoice("Evolução", mode, listOf("Diária", "Semanal", "Mensal", "Anual", "Acumulada", "Média móvel 7", "Média móvel 30"), { it }) { mode = it }
    val points = when (mode) { "Semanal" -> data.weekly; "Mensal" -> data.monthly; "Anual" -> data.yearly; "Acumulada" -> data.cumulative; "Média móvel 7" -> data.moving7; "Média móvel 30" -> data.moving30; else -> data.daily }
    ReadingChart(mode, points, mode == "Acumulada" || mode.startsWith("Média")) { point ->
        val end = when (mode) { "Semanal" -> point.date.plusDays(6); "Mensal" -> point.date.withDayOfMonth(point.date.lengthOfMonth()); "Anual" -> point.date.withDayOfYear(point.date.lengthOfYear()); "Acumulada" -> point.date; "Média móvel 7" -> point.date; "Média móvel 30" -> point.date; else -> point.date }.coerceAtMost(data.window.end)
        val start = when (mode) { "Acumulada" -> data.window.start; "Média móvel 7" -> point.date.minusDays(6); "Média móvel 30" -> point.date.minusDays(29); else -> point.date }.coerceAtLeast(data.window.start)
        onSelect(ReadingWindow(start, end))
    }
    if (mode == "Mensal") {
        data.monthly.zipWithNext().takeLast(3).forEach { (previous, current) ->
            Text("${current.date.year}-${current.date.monthValue}: ${if (previous.value == 0.0) "sem base anterior" else "${((current.value - previous.value) * 100 / previous.value).display()}%"} · diferença ${(current.value - previous.value).display()}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable private fun ReadingHeatmap(data: ReadingMetrics, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    var year by rememberSaveable { mutableIntStateOf(today.year) }
    val counts = remember(data.events) { data.events.mapNotNull { it.date() }.groupingBy { it }.eachCount() }
    val start = weekStart(LocalDate.of(year, 1, 1))
    val end = LocalDate.of(year, 12, 31)
    val weeks = (ChronoUnit.DAYS.between(start, end) / 7 + 1).toInt()
    AnalyticsCard("Calendário de atividade · $year") {
        FlowRow {
            TextButton(onClick = { if (year > 1) year-- }) { Text("‹ Ano anterior") }
            TextButton(onClick = { if (year < today.year) year++ }, enabled = year < today.year) { Text("Próximo ano ›") }
        }
        Text("Segunda → domingo · intensidade = leituras · células fora do filtro ficam desativadas.", style = MaterialTheme.typography.bodySmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items((0 until weeks).toList()) { week ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val monday = start.plusDays(week * 7L)
                    Text(if (monday.year == year && monday.dayOfMonth <= 7) monday.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) else "", modifier = Modifier.width(48.dp).heightIn(min = 24.dp), style = MaterialTheme.typography.labelSmall, color = PanelPalette.muted)
                    repeat(7) { day ->
                        val date = start.plusDays(week * 7L + day)
                        val count = counts[date] ?: 0
                        val enabled = date.year == year && date <= today && date in data.window
                        Box(Modifier.size(48.dp).clickable(enabled) { onSelect(date) }
                            .semantics { contentDescription = "$date: $count leituras" }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(32.dp).background(
                                if (!enabled) PanelPalette.background else if (count == 0) PanelPalette.raised
                                else PanelPalette.brand.copy(alpha = (0.25f + count.coerceAtMost(5) * 0.15f)),
                                PanelShape.control
                            ))
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun ReadingHabits(data: ReadingMetrics, today: LocalDate) {
    AnalyticsCard("Reading Habits") {
        val names = listOf("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo")
        Text("Média por dia da semana", style = MaterialTheme.typography.labelLarge, color = PanelPalette.muted)
        data.weekdayAverages.forEach { (day, value) ->
            AnalyticsBar(names[day.value - 1], value.display(),
                (value / (data.weekdayAverages.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0)).toFloat())
        }
        val weekdayTotals = data.daily.groupBy { it.date.dayOfWeek }.mapValues { (_, values) -> values.sumOf { it.value } }
        val best = weekdayTotals.maxByOrNull { it.value }
        val least = weekdayTotals.minByOrNull { it.value }
        Text(if (data.activeDays == 0) "Sem atividade para comparar hábitos." else "Maior volume: ${names[best!!.key.value - 1]} · menor: ${names[least!!.key.value - 1]}")
        val weekdays = data.daily.filter { it.date.dayOfWeek.value <= 5 }
        val weekends = data.daily.filter { it.date.dayOfWeek.value > 5 }
        fun avg(points: List<ReadingPoint>) = if (points.isEmpty()) 0.0 else points.sumOf { it.value } / points.size
        Text("Dias úteis: ${avg(weekdays).display()}/dia · fim de semana: ${avg(weekends).display()}/dia")
        Text("${data.activePercent.display()}% dos dias ativos · ${data.perActiveDay.display()} quadrinhos por dia ativo")
        if (data.hours.isEmpty()) Text("Horários não disponíveis neste filtro.")
        else {
            Text("Horários conhecidos (${data.hours.values.sum()} registros)")
            data.hours.forEach { (hour, count) ->
                AnalyticsBar("${hour.toString().padStart(2, '0')}h", count.toString(),
                    count.toFloat() / (data.hours.values.maxOrNull() ?: 1))
            }
        }
    }
    AnalyticsCard("Sequências de leitura") {
        Text("Atual: ${data.currentStreak?.days ?: 0} dias · início ${data.currentStreak?.start ?: "—"}")
        Text("Maior no filtro: ${data.streaks.maxOfOrNull { it.days } ?: 0} dias")
        Text("Dias ativos no mês: ${data.daily.count { it.value > 0 && it.date.year == today.year && it.date.month == today.month }}")
        Text("Sequências respeitam o filtro global; selecione Todo o período para recordes históricos.", style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.heightIn(max = 220.dp)) {
            items(data.streaks.asReversed(), key = { it.start.toString() }) { streak -> Text("${streak.start} — ${streak.end} · ${streak.days} dias") }
        }
    }
}
