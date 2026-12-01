package com.lucafilippi.panelpath.data

import com.google.gson.*
import java.io.*
import java.time.*

private val backupJson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()

fun writeBackup(data: PanelBackup, output: Writer) = backupJson.toJson(data, output)

fun readBackup(input: InputStream): PanelBackup {
    // Limit import memory and reject missing fields (Gson otherwise defaults absent numbers to zero).
    val limit = 64 * 1024 * 1024
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(bytes.size() + count <= limit) { "Backup exceeds the 64 MiB import limit." }
        bytes.write(buffer, 0, count)
    }
    val reader = com.google.gson.stream.JsonReader(InputStreamReader(ByteArrayInputStream(bytes.toByteArray()),
        Charsets.UTF_8.newDecoder()))
    val root = backupJson.getAdapter(JsonElement::class.java).read(reader).asJsonObject
    require(reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT) { "Unexpected data after the backup." }
    require(root.get("format")?.asString == "PanelPath" && root.get("schemaVersion")?.asString == "1") { "Unsupported PanelPath backup format." }
    val required = mapOf(
        "issues" to "id source title series number status addedAt modifiedAt inLibrary queued queuePosition",
        "series" to "id metronId title savedAt inLibrary favorite",
        "sagas" to "id name description createdAt updatedAt",
        "entries" to "id sagaId type position",
        "tracked" to "id entryId issueId position",
        "events" to "id issueId createdAt reread automatic requestId",
        "goals" to "id name period target enabled createdDate"
    )
    val bools = setOf("inLibrary", "favorite", "queued", "reread", "automatic", "enabled")
    val ints = setOf("addedAt", "modifiedAt", "savedAt", "createdAt", "updatedAt", "metronId", "position", "queuePosition", "target", "key", "libraryTab")
    fun verify(row: JsonObject, fields: String) = fields.split(' ').forEach { field ->
        val value = row.get(field)
        require(value?.isJsonPrimitive == true) { "Missing or invalid backup field: $field." }
        val primitive = value.asJsonPrimitive
        require(when (field) {
            in bools -> primitive.isBoolean
            in ints -> primitive.isNumber && primitive.asString.toLongOrNull() != null &&
                (field.endsWith("At") || primitive.asString.toIntOrNull() != null)
            else -> primitive.isString
        }) { "Invalid backup field: $field." }
    }
    verify(root, "format appVersion exportedAt")
    required.forEach { (key, fields) ->
        require(root.get(key)?.isJsonArray == true) { "Missing backup section: $key." }
        root.getAsJsonArray(key).forEach { verify(it.asJsonObject, fields) }
    }
    require(root.get("preferences")?.isJsonObject == true) { "Missing backup preferences." }
    verify(root.getAsJsonObject("preferences"), "key libraryTab libraryFilter librarySort")
    return backupJson.fromJson(root, PanelBackup::class.java).also(::validateBackup)
}

internal fun validateBackup(data: PanelBackup) {
    require(data.format == "PanelPath" && data.schemaVersion == 1 && data.appVersion.isNotBlank()) { "Unsupported PanelPath backup format." }
    Instant.parse(data.exportedAt)
    fun <T> unique(items: List<T>, label: String): Set<T> = items.toSet().also {
        require(it.size == items.size && items.none { value -> value is String && value.isBlank() }) { "Invalid or duplicate $label." }
    }
    val issueIds = unique(data.issues.map { it.id }, "issue IDs")
    val seriesIds = unique(data.series.map { it.id }, "series IDs")
    val sagaIds = unique(data.sagas.map { it.id }, "saga IDs")
    val entryIds = unique(data.entries.map { it.id }, "entry IDs")
    val seriesEntries = data.entries.filter { it.type == SagaEntryType.SERIES }.map { it.id }.toSet()
    unique(data.issues.mapNotNull { it.metronId }, "Metron issue IDs")
    unique(data.series.map { it.metronId }, "Metron series IDs")
    unique(data.tracked.map { it.id }, "membership IDs")
    unique(data.tracked.map { it.entryId to it.issueId }, "saga membership")
    unique(data.events.map { it.id }, "reading IDs")
    unique(data.events.map { it.requestId }, "reading request IDs")
    unique(data.goals.map { it.id }, "goal IDs")
    require(data.issues.all { row -> row.source in SourceType.entries && row.status in ReadingStatus.entries &&
        (row.rating == null || row.rating in 0..5) && (!row.queued || row.status != ReadingStatus.COMPLETED) }) { "Invalid issue data." }
    require(data.entries.all {
        it.sagaId in sagaIds && it.id in entryIds && it.position >= 0 && when (it.type) {
            SagaEntryType.ISSUE -> it.issueId in issueIds && it.seriesId == null
            SagaEntryType.SERIES -> it.seriesId in seriesIds && it.issueId == null
            else -> false
        }
    } && data.tracked.all { it.entryId in seriesEntries && it.issueId in issueIds && it.position >= 0 }) { "Invalid saga links." }
    require(data.events.all { it.issueId in issueIds && (it.readTime == null || it.readDate != null) }) { "Invalid reading history links." }
    data.events.forEach { event ->
        event.readDate?.let(LocalDate::parse)
        event.readTime?.let(LocalTime::parse)
        event.readMonth?.let(YearMonth::parse)
    }
    data.goals.forEach {
        require(it.target > 0 && it.name.isNotBlank()) { "Invalid reading goal." }
        GoalPeriod.valueOf(it.period)
        val created = LocalDate.parse(it.createdDate)
        it.deadline?.let { date -> require(LocalDate.parse(date) >= created) { "Invalid reading goal deadline." } }
    }
    val prefs = data.preferences
    require(prefs.key == 0 && prefs.libraryTab in 0..3 && (prefs.profileId == null || (!prefs.profileId.isBlank() && prefs.profileName != null && prefs.profileCreated != null))) { "Invalid preferences." }
    LibraryFilter.valueOf(prefs.libraryFilter)
    LibrarySort.valueOf(prefs.librarySort)
}

private fun Writer.csv(vararg fields: Any?) {
    append(fields.joinToString(",") { field ->
        // Prevent user-provided titles from executing as formulas in spreadsheets.
        val value = field?.toString().orEmpty()
        val protect = field is String && (value.firstOrNull() in listOf('\t', '\r', '\n') || value.trimStart().firstOrNull() in listOf('=', '+', '-', '@'))
        "\"" + (if (protect) "'$value" else value).replace("\"", "\"\"") + "\""
    }).append("\r\n")
}

fun writeReadingCsv(data: PanelBackup, output: Writer) = with(output) {
    csv("title", "series", "volume", "issue", "publication_date", "status", "reading_date", "reading_time", "rating", "favorite", "api_id", "reread", "publication_year")
    val events = data.events.groupBy { it.issueId }
    val parents = data.series.associateBy { it.metronId }
    data.issues.forEach { issue ->
        val parent = parents[issue.metronSeriesId]
        (events[issue.id]?.map { it } ?: listOf(null)).forEach { event ->
            csv(issue.title.validTitle(), parent?.title.validTitle() ?: issue.series.validTitle(), issue.volume ?: parent?.volume,
                issue.number, issue.publicationDate, issue.status.name, event?.readDate ?: event?.readMonth, event?.readTime,
                issue.rating, parent?.favorite, issue.metronId, event?.reread, issue.year)
        }
    }
}

fun writeStatisticsCsv(data: PanelBackup, output: Writer) = with(output) {
    csv("metric", "period", "label", "count")
    val dates = data.events.mapNotNull { it.date() }
    fun counts(metric: String, labels: List<String>) {
        labels.groupingBy { it }.eachCount().toSortedMap().forEach { (period, count) -> csv(metric, period, null, count) }
    }
    counts("day", dates.map { it.toString() })
    counts("week_start_monday", dates.map { weekStart(it).toString() })
    val months = data.events.mapNotNull { it.date()?.let(YearMonth::from)?.toString() ?: it.readMonth }
    counts("month", months)
    counts("year", months.map { it.substringBeforeLast('-') })
    counts("weekday", dates.map { it.dayOfWeek.name })
    val completions = data.events.filter { !it.reread }.associateBy { it.issueId }
    val bySeries = data.issues.groupBy { it.metronSeriesId }
    data.series.forEach { series ->
        val members = bySeries[series.metronId].orEmpty()
        if (series.issueCount != null && series.issueCount > 0 && members.size == series.issueCount && members.all { it.status == ReadingStatus.COMPLETED }) {
            val firstDates = members.mapNotNull { completions[it.id]?.readDate }
            csv("completed_series", firstDates.maxOrNull()?.takeIf { firstDates.size == members.size }, series.title, 1)
        }
    }
    val ratings = data.issues.mapNotNull { it.rating }.groupingBy { it }.eachCount()
    (0..5).forEach { csv("rating_distribution", null, it, ratings[it] ?: 0) }
    csv("unknown_reading_date", null, null, data.events.count { it.readDate == null && it.readMonth == null })
}
