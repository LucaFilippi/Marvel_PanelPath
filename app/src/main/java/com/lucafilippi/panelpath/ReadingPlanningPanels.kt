@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.time.temporal.ChronoUnit

@Composable internal fun ReadingPeriodComparison(events: List<ReadingEvent>, window: ReadingWindow, today: LocalDate) {
    var aStart by rememberSaveable { mutableStateOf(window.start.toString()) }
    var aEnd by rememberSaveable { mutableStateOf(window.end.toString()) }
    var bStart by rememberSaveable { mutableStateOf(window.previous().start.toString()) }
    var bEnd by rememberSaveable { mutableStateOf(window.previous().end.toString()) }
    var custom by rememberSaveable { mutableStateOf(false) }
    val a = if (custom) runCatching { ReadingWindow(LocalDate.parse(aStart), LocalDate.parse(aEnd)).also { require(it.end <= today) } }.getOrNull() else window
    val b = if (custom) runCatching { ReadingWindow(LocalDate.parse(bStart), LocalDate.parse(bEnd)).also { require(it.end <= today) } }.getOrNull() else window.previous()
    AnalyticsCard("Comparar períodos") {
        Text("Mesmo filtro de série, saga, editora e tipo. O período de comparação pode ficar fora do intervalo principal.", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!custom, { custom = false }, label = { Text("Anterior equivalente") })
            FilterChip(custom, { custom = true }, label = { Text("Dois intervalos") })
        }
        if (custom) {
            OutlinedTextField(aStart, { aStart = it }, label = { Text("A: início AAAA-MM-DD") }, singleLine = true)
            OutlinedTextField(aEnd, { aEnd = it }, label = { Text("A: fim AAAA-MM-DD") }, singleLine = true)
            OutlinedTextField(bStart, { bStart = it }, label = { Text("B: início AAAA-MM-DD") }, singleLine = true)
            OutlinedTextField(bEnd, { bEnd = it }, label = { Text("B: fim AAAA-MM-DD") }, singleLine = true)
        }
        if (a == null || b == null) Text("Revise os intervalos: datas válidas, em ordem, sem incluir o futuro.", color = MaterialTheme.colorScheme.error)
        else {
            val comparison = compareReadings(events, a, b)
            AnalyticsMetrics(listOf(
                "A · ${a.start} — ${a.end}" to "${comparison.current}",
                "B · ${b.start} — ${b.end}" to "${comparison.previous}"
            ))
            Text("Diferença: ${comparison.difference} · ${comparison.percent?.let { "${it.display()}%" } ?: "sem base percentual (B = 0)"}")
            val paceA = comparison.current.toDouble() / a.days
            val paceB = comparison.previous.toDouble() / b.days
            Text("Ritmo: ${paceA.display()}/dia versus ${paceB.display()}/dia · ${if (paceB == 0.0) "sem base percentual" else "${((paceA - paceB) * 100 / paceB).display()}%"}")
        }
    }
}

@Composable internal fun ReadingRankings(data: ReadingMetrics, issues: Map<String, SavedIssue>, series: List<SavedSeries>, all: List<ReadingEvent>) {
    AnalyticsCard("Ranking pessoal") {
        var mode by rememberSaveable { mutableStateOf("Séries") }
        AnalyticsChoice("Ranking", mode, listOf("Séries", "Dias", "Semanas", "Meses", "Anos", "Séries concluídas"), { it }) { mode = it }
        val rows: List<Pair<String, Int>> = when (mode) {
            "Séries" -> data.events.groupBy { event -> issues[event.issueId]?.let(::seriesIdentity) ?: event.issueId }.values.map { group ->
                val issue = issues[group.first().issueId]
                "${issue?.series?.ifBlank { issue.title } ?: "Série"}${series.find { it.metronId == issue?.metronSeriesId }?.year?.let { " ($it)" }.orEmpty()}" to group.size
            }
            "Séries concluídas" -> {
                val firstDates = all.filter { !it.reread }.groupBy { it.issueId }.mapValues { (_, events) -> events.mapNotNull { it.date() }.minOrNull() }
                series.mapNotNull { parent ->
                    val known = issues.values.filter { it.metronSeriesId == parent.metronId }
                    if (parent.issueCount == null || parent.issueCount <= 0 || known.size != parent.issueCount || known.any { firstDates[it.id] == null }) null
                    else known.mapNotNull { firstDates[it.id] }.maxOrNull()?.takeIf { it in data.window }?.let { date -> "${parent.title} · $date" to 1 }
                }
            }
            else -> (when (mode) { "Dias" -> data.daily; "Semanas" -> data.weekly; "Meses" -> data.monthly; else -> data.yearly }).filter { it.value > 0 }.map { it.date.toString() to it.value.toInt() }
        }
        if (rows.isEmpty()) Text("Sem registros suficientes para este ranking.")
        rows.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(10).forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${index + 1}.", color = PanelPalette.muted, style = MaterialTheme.typography.labelLarge)
                Text(row.first, Modifier.weight(1f))
                Text(row.second.toString(), style = MaterialTheme.typography.labelLarge)
            }
            HorizontalDivider(color = PanelPalette.border)
        }
        if (mode == "Séries concluídas") Text("Exige catálogo conhecido completo e datas de primeira leitura para todos os números.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable internal fun ReadingGoalsPanel(vm: PanelViewModel, goals: List<ReadingGoal>, data: ReadingMetrics, today: LocalDate) {
    var editing by remember { mutableStateOf<ReadingGoal?>(null) }
    var creating by remember { mutableStateOf(false) }
    val pace = readingPace(data.events, data.window, 30, today)
    if (creating || editing != null) {
        val initial = editing
        var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
        var period by remember(initial) { mutableStateOf(initial?.period ?: GoalPeriod.MONTHLY.name) }
        var target by remember(initial) { mutableStateOf(initial?.target?.toString() ?: "") }
        var deadline by remember(initial) { mutableStateOf(initial?.deadline ?: "") }
        val parsed = deadline.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val valid = name.isNotBlank() && (target.toIntOrNull() ?: 0) > 0 && (period != GoalPeriod.LIFETIME.name || deadline.isBlank() || (parsed != null && parsed >= today))
        AlertDialog(onDismissRequest = { creating = false; editing = null }, title = { Text(if (initial == null) "Nova meta" else "Editar meta") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Nome") })
                AnalyticsChoice("Tipo", period, GoalPeriod.values().map { it.name }, { goalPeriodLabel(it) }) { period = it }
                OutlinedTextField(target, { target = it }, label = { Text("Quantidade de leituras") }, singleLine = true)
                if (period == GoalPeriod.LIFETIME.name) OutlinedTextField(deadline, { deadline = it }, label = { Text("Prazo opcional AAAA-MM-DD") })
                Text("Metas diária/semanal/mensal/anual se renovam a cada período. O histórico usa todas as leituras do filtro. Projeção baseada no ritmo observado de 30 dias.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(enabled = valid, onClick = {
            val goal = (initial ?: ReadingGoal(name = name.trim(), period = period, target = target.toInt())).copy(name = name.trim(), period = period, target = target.toInt(), deadline = if (period == GoalPeriod.LIFETIME.name) deadline.takeIf { it.isNotBlank() } else null)
            vm.saveReadingGoal(goal) { creating = false; editing = null }
        }) { Text("Salvar") } }, dismissButton = { TextButton(onClick = { creating = false; editing = null }) { Text("Cancelar") } })
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { creating = true }) { Text("+ Nova meta") }
        if (goals.isEmpty()) Text("Defina uma meta para acompanhar sua evolução.")
        goals.forEach { goal ->
            val progress = goalProgress(goal, data.events, today, pace)
            AnalyticsCard("${goal.name} · ${goalPeriodLabel(goal.period)}${if (!goal.enabled) " (desativada)" else ""}") {
                if (goal.enabled) {
                    Text("${progress.percent.display()}%", style = metricType,
                        color = if (progress.remaining == 0) PanelPalette.success else PanelPalette.ink)
                    Text("${progress.completed} / ${goal.target} · faltam ${progress.remaining}", color = PanelPalette.muted)
                    PanelProgress((progress.percent / 100).toFloat(), Modifier.fillMaxWidth())
                    Text(if (progress.daysLeft == Long.MAX_VALUE) "Sem prazo definido" else "${progress.daysLeft} dias restantes · ${progress.requiredDaily.display()} leituras/dia necessárias")
                    Text("Conclusão estimada: ${progress.projectedDate ?: "ritmo insuficiente para estimar"}")
                    if (progress.projectedDate != null && progress.projectedDate > progress.window.end) Text("No ritmo atual, a previsão ultrapassa o prazo.", color = PanelPalette.accent)
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { editing = goal }) { Text("Editar") }
                    TextButton(onClick = { vm.saveReadingGoal(goal.copy(enabled = !goal.enabled)) }) { Text(if (goal.enabled) "Desativar" else "Ativar") }
                    TextButton(onClick = { vm.deleteReadingGoal(goal.id) }) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        Text("O progresso das metas respeita todos os filtros globais selecionados.", style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
    }
}
private fun goalPeriodLabel(value: String) = when (GoalPeriod.valueOf(value)) {
    GoalPeriod.DAILY -> "Diária"; GoalPeriod.WEEKLY -> "Semanal"; GoalPeriod.MONTHLY -> "Mensal"; GoalPeriod.YEARLY -> "Anual"; GoalPeriod.LIFETIME -> "Histórica"
}

@Composable internal fun ReadingForecast(data: ReadingMetrics, today: LocalDate, issues: List<SavedIssue>, series: List<SavedSeries>, sagas: List<Saga>,
    entries: List<SagaEntry>, tracked: List<SagaTrackedIssue>, seriesKey: String?, sagaIds: Set<String>?, publisher: String?) {
    var reference by rememberSaveable { mutableIntStateOf(30) }
    var simulation by rememberSaveable { mutableStateOf("") }
    var selectedSeries by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSaga by rememberSaveable { mutableStateOf<String?>(null) }
    val pace = readingPace(data.events, data.window, reference, today)
    val simulated = simulation.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 && it <= 1_000_000 }
    val effective = simulated ?: pace
    val eligible = issues.filter { (seriesKey == null || seriesIdentity(it) == seriesKey) && (sagaIds == null || it.id in sagaIds) && (publisher == null || it.publisher == publisher) }
    val targets = readingTargets(issues, series, seriesKey, sagaIds, publisher)
    val eligibleSagas = sagas.filter { saga -> sagaOrderedIssueIds(entries.filter { it.sagaId == saga.id }, tracked).any { id -> eligible.any { it.id == id } } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnalyticsCard("Reading Forecast · estimativas") {
            AnalyticsChoice("Referência", reference, listOf(7, 30, 90), { "$it dias" }) { reference = it }
            Text("${pace.display()} leituras/dia", style = MaterialTheme.typography.headlineSmall)
            Text("Ritmo observado no filtro global. Períodos antigos sem interseção não fornecem ritmo atual.",
                color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(simulation, { simulation = it }, label = { Text("Simular leituras/dia") }, modifier = Modifier.fillMaxWidth(), isError = simulation.isNotBlank() && simulated == null, singleLine = true)
            Text("Projeções são estimativas, incluem releituras no ritmo observado e não garantem a conclusão de conteúdos pendentes.", color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            if (effective <= 0) Text("Registre leituras recentes ou informe um ritmo para simular.")
            val monthCount = data.events.count { it.date()?.let { date -> date.year == today.year && date.month == today.month } == true }
            val yearCount = data.events.count { it.date()?.year == today.year }
            Text("Até o fim do mês: ${(monthCount + effective * (today.lengthOfMonth() - today.dayOfMonth)).display()} leituras no mês")
            Text("Até o fim do ano: ${(yearCount + effective * (today.lengthOfYear() - today.dayOfYear)).display()} leituras no ano")
            listOf(30, 90, 365).forEach { days -> Text("Próximos $days dias: ${(effective * days).display()} leituras") }
        }
        AnalyticsCard("Estimativa para concluir") {
            AnalyticsChoice("Série", selectedSeries, listOf(null) + targets.map { it.key }, { key -> targets.find { it.key == key }?.name ?: "Selecionar" }) { selectedSeries = it }
            targets.find { it.key == selectedSeries }?.let { target ->
                Text("${target.name}: ${target.remaining} pendentes${if (!target.totalKnown) " conhecidos no filtro (catálogo parcial)" else ""} · ${forecastDate(target.remaining, effective, today) ?: "sem estimativa"}")
            }
            AnalyticsChoice("Saga", selectedSaga, listOf(null) + eligibleSagas.map { it.id }, { id -> eligibleSagas.find { it.id == id }?.name ?: "Selecionar" }) { selectedSaga = it }
            selectedSaga?.takeIf { id -> eligibleSagas.any { it.id == id } }?.let { id ->
                val ordered = sagaOrderedIssueIds(entries.filter { it.sagaId == id }, tracked).toSet()
                val pending = eligible.count { it.id in ordered && it.status != ReadingStatus.COMPLETED }
                Text("Saga: $pending pendentes no filtro · ${forecastDate(pending, effective, today) ?: "sem estimativa"}")
            }
            val pending = libraryPendingReadings(issues, series, seriesKey, sagaIds, publisher)
            Text("Biblioteca: $pending pendentes · ${forecastDate(pending, effective, today) ?: "sem estimativa"}")
            Text("Séries sem total de catálogo incluem apenas as edições conhecidas.", style = MaterialTheme.typography.bodySmall)
            Text("Datas pressupõem dedicar o ritmo inteiro ao destino escolhido, sem novas adições. O mesmo quadrinho é contado uma única vez.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
