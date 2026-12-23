package com.lucafilippi.panelpath.data

import com.google.gson.*
import java.io.*
import java.time.*

private val backupJson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()

fun writeBackup(data: PanelBackup, output: Writer) = backupJson.toJson(data, output)

fun readBackup(input: InputStream): PanelBackup = parseRows(readBackupRoot(input))

internal fun writeUniverseBackup(data: UniverseBackup, output: Writer) = backupJson.toJson(data, output)

internal fun readUniverseBackup(input: InputStream): UniverseBackup {
    val root = readBackupRoot(input)
    val version = root.get("schemaVersion")?.asString
    if (version != "3" && version != "4") {
        val legacy = parseRows(root)
        return UniverseBackup(appVersion = legacy.appVersion, exportedAt = legacy.exportedAt,
            preferences = legacy.preferences, universes = legacy.partitionLegacy(includeEmptyDc = false))
    }
    val partitions = root.getAsJsonObject("universes")
    val shared = root.getAsJsonObject("preferences")
    val data = UniverseBackup(
        schemaVersion = version.toInt(),
        folders = if (version == "4") {
            val block = root.getAsJsonObject("folders")
            val folders = block.getAsJsonArray("folders").map { element ->
                val row = element.asJsonObject
                val name = requireNotNull(row.text("name")).trim()
                LibraryFolder(id = requireNotNull(row.text("id")), name = name,
                    createdAt = row.get("createdAt").asLong, updatedAt = row.get("updatedAt").asLong)
            }
            val members = block.getAsJsonArray("members").mapNotNull { element ->
                val row = element.asJsonObject
                val target = row.obj("target") ?: return@mapNotNull null
                val home = Universe.entries.find { it.name == target.text("universe") } ?: return@mapNotNull null
                val kind = FolderKind.entries.find { it.name == target.text("kind") } ?: return@mapNotNull null
                FolderMember(row.text("folderId") ?: return@mapNotNull null,
                    FolderTarget(home, kind, target.text("itemId") ?: return@mapNotNull null))
            }
            FolderBackup(folders, members.distinct())
        } else null,
        globalGoals = root.get("globalGoals")?.asBoolean ?: false,
        format = root.get("format").asString,
        appVersion = root.get("appVersion").asString,
        exportedAt = root.get("exportedAt").asString,
        preferences = backupJson.fromJson(shared, BackupPreferences::class.java),
        universes = partitions.entrySet().associate { (key, value) ->
            Universe.valueOf(key) to parseRows(value.asJsonObject.deepCopy().apply { add("preferences", shared) })
                .copy(preferences = BackupPreferences())
        }
    )
    return data.also(::validateUniverseBackup)
}

private fun readBackupRoot(input: InputStream): JsonObject {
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
    return root
}

private fun parseRows(root: JsonObject): PanelBackup {
    require(root.get("format")?.asString == "PanelPath" && root.get("schemaVersion")?.asString in setOf("1", "2")) { "Unsupported PanelPath backup format." }
    val required = mapOf(
        "issues" to "id source title series number status addedAt modifiedAt inLibrary queued queuePosition",
        "series" to "id metronId title savedAt inLibrary favorite",
        "sagas" to "id name description createdAt updatedAt",
        "entries" to "id sagaId type position",
        "tracked" to "id entryId issueId position",
        "events" to "id issueId createdAt reread automatic requestId",
        "goals" to "id name period target enabled createdDate"
    )
    val bools = setOf("inLibrary", "favorite", "queued", "reread", "automatic", "enabled", "isInPhysicalCollection", "collectionOnly")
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
        root.getAsJsonArray(key).forEach {
            val row = it.asJsonObject
            verify(row, fields)
            if (key == "issues") {
                if (row.has("isInPhysicalCollection")) verify(row, "isInPhysicalCollection")
                if (row.has("collectionOnly")) verify(row, "collectionOnly")
            }
        }
    }
    require(root.get("preferences")?.isJsonObject == true) { "Missing backup preferences." }
    verify(root.getAsJsonObject("preferences"), "key libraryTab libraryFilter librarySort")
    return backupJson.fromJson(root, PanelBackup::class.java).also(::validateBackup)
}

internal fun validateBackup(data: PanelBackup) {
    require(data.format == "PanelPath" && data.schemaVersion in 1..2 && data.appVersion.isNotBlank()) { "Unsupported PanelPath backup format." }
    Instant.parse(data.exportedAt)
    fun <T> unique(items: List<T>, label: String): Set<T> = items.toSet().also {
        require(it.size == items.size && items.none { value -> value is String && value.isBlank() }) { "Invalid or duplicate $label." }
    }
    val issueIds = unique(data.issues.map { it.id }, "issue IDs")
    val seriesIds = unique(data.series.map { it.id }, "series IDs")
    val sagaIds = unique(data.sagas.map { it.id }, "saga IDs")
    val entryIds = unique(data.entries.map { it.id }, "entry IDs")
    val seriesEntries = data.entries.filter { it.type == SagaEntryType.SERIES }.map { it.id }.toSet()
    unique(data.issues.mapNotNull { it.metronId }, "catalog issue IDs")
    unique(data.series.map { it.metronId }, "catalog series IDs")
    if (data.schemaVersion == 2) {
        require(data.issues.all { issue ->
            val provider = issue.metronId?.let(ComicProvider::fromKey)
            (issue.metronId == null || provider?.source == issue.source ||
                (provider == ComicProvider.METRON && issue.source == SourceType.MANUAL)) &&
                (issue.metronSeriesId == null || ComicProvider.fromKey(issue.metronSeriesId) != null) &&
                issue.catalogLinks().valid()
        } && data.series.all { series ->
            val provider = ComicProvider.fromKey(series.metronId)
            provider != null && (series.source == null || series.source == provider.source.name) && series.catalogLinks().valid()
        }) {
            "Invalid catalog identifiers."
        }
    }
    unique(data.tracked.map { it.id }, "membership IDs")
    unique(data.tracked.map { it.entryId to it.issueId }, "saga membership")
    unique(data.events.map { it.id }, "reading IDs")
    unique(data.events.map { it.requestId }, "reading request IDs")
    unique(data.goals.map { it.id }, "goal IDs")
    require(data.issues.all { row -> row.source in SourceType.entries && row.status in ReadingStatus.entries &&
        RatingCategory.entries.all { category -> row.score(category)?.let { it in 0..5 } != false } &&
        row.credits.orEmpty().all { !it.name.isNullOrBlank() && !it.role.isNullOrBlank() } && (!row.queued || row.status != ReadingStatus.COMPLETED) }) { "Invalid issue data." }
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
    csv("title", "series", "volume", "issue", "publication_date", "status", "reading_date", "reading_time", "rating", "favorite", "api_id", "reread", "publication_year", "provider", "panelpath_id", "metron_id", "gcd_id", "comic_vine_id",
        "story_rating", "artwork_rating", "cover_rating", "cover_variant")
    val events = data.events.groupBy { it.issueId }
    val parents = data.series.associateBy { it.metronId }
    data.issues.forEach { issue ->
        val parent = parents[issue.metronSeriesId] ?: data.series.singleOrNull { it.matchesCatalogId(issue.metronSeriesId) }
        val links = issue.catalogLinks()
        (events[issue.id]?.map { it } ?: listOf(null)).forEach { event ->
            csv(issue.title.validTitle(), parent?.title.validTitle() ?: issue.series.validTitle(), issue.volume ?: parent?.volume,
                issue.number, issue.publicationDate, issue.status.name, event?.readDate ?: event?.readMonth, event?.readTime,
                issue.rating, parent?.favorite, issue.metronId?.let { ComicProvider.fromKey(it)?.externalId(it) },
                event?.reread, issue.year, issue.source.name, issue.id, links.metron, links.gcd, links.comicVine,
                issue.storyRating, issue.artworkRating, issue.coverRating, issue.coverVariant)
        }
    }
}

fun writeStatisticsCsv(data: PanelBackup, output: Writer, events: List<ReadingEvent> = data.events) = with(output) {
    csv("metric", "period", "label", "count")
    val dates = events.mapNotNull { it.date() }
    fun counts(metric: String, labels: List<String>) {
        labels.groupingBy { it }.eachCount().toSortedMap().forEach { (period, count) -> csv(metric, period, null, count) }
    }
    counts("day", dates.map { it.toString() })
    counts("week_start_monday", dates.map { weekStart(it).toString() })
    val months = events.mapNotNull { it.date()?.let(YearMonth::from)?.toString() ?: it.readMonth }
    counts("month", months)
    counts("year", months.map { it.substringBeforeLast('-') })
    counts("weekday", dates.map { it.dayOfWeek.name })
    val completions = data.events.filter { !it.reread }.associateBy { it.issueId }
    val bySeries = data.issues.filterNot { it.collectionOnly }.withCanonicalSeries(data.series).groupBy { it.metronSeriesId }
    data.series.forEach { series ->
        val members = bySeries[series.metronId].orEmpty()
        if (series.issueCount != null && series.issueCount > 0 && members.size == series.issueCount && members.all { it.status == ReadingStatus.COMPLETED }) {
            val firstDates = members.mapNotNull { completions[it.id]?.readDate }
            csv("completed_series", firstDates.maxOrNull()?.takeIf { firstDates.size == members.size }, series.title, 1)
        }
    }
    for (category in RatingCategory.entries) {
        val ratings = data.issues.mapNotNull { it.score(category) }.groupingBy { it }.eachCount()
        val prefix = if (category == RatingCategory.OVERALL) "" else category.name.lowercase() + "_"
        (0..5).forEach { csv("${prefix}rating_distribution", null, it, ratings[it] ?: 0) }
    }
    val stats = ratingStatistics(data.issues, data.series, data.events)
    stats.averages.forEach { (category, value) -> csv("average_rating", null, category.name, value) }
    csv("rated_covers", null, null, stats.ratedCovers)
    csv("five_star_covers", null, null, stats.fiveStarCovers)
    csv("cover_minus_interior", null, null, stats.averageDifference)
    stats.byPublisher.forEach { (publisher, average) -> csv("average_cover_rating", null, publisher, average) }
    csv("unknown_reading_date", null, null, events.count { it.readDate == null && it.readMonth == null })
}

private fun CatalogLinks.valid() = (metron == null || metron > 0) &&
    (gcd == null || gcd in 1..Int.MAX_VALUE / 2) && (comicVine == null || comicVine in 1..Int.MAX_VALUE / 2)
