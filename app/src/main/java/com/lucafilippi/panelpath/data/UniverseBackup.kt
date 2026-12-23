package com.lucafilippi.panelpath.data

import java.time.Instant
import java.util.UUID

internal data class UniverseBackup(
    val format: String = "PanelPath",
    val schemaVersion: Int = 3,
    val appVersion: String,
    val exportedAt: String = Instant.now().toString(),
    val preferences: BackupPreferences,
    val universes: Map<Universe, PanelBackup>,
    val globalGoals: Boolean = false,
    val folders: FolderBackup? = null
)

internal fun PanelBackup.partitionLegacy(includeEmptyDc: Boolean = true): Map<Universe, PanelBackup> {
    val seriesHomes = series.associate { it.id to (publisherUniverse(it.publisher) ?: Universe.MARVEL) }
    val seriesByKey = series.associateBy { it.metronId }
    val issueHomes = issues.associate { issue ->
        issue.id to (publisherUniverse(issue.publisher)
            ?: issue.metronSeriesId?.let(seriesByKey::get)?.let { seriesHomes[it.id] }
            ?: Universe.MARVEL)
    }
    val entryHomes = entries.associate { entry ->
        entry.id to (entry.issueId?.let(issueHomes::getValue) ?: seriesHomes.getValue(checkNotNull(entry.seriesId)))
    }
    val entriesById = entries.associateBy { it.id }
    val converted = tracked.filter { issueHomes[it.issueId] != entryHomes[it.entryId] }
    val nonemptySagas = entries.map { it.sagaId }.toSet()

    return Universe.entries.mapNotNull { universe ->
        val localEntries = entries.filter { entryHomes[it.id] == universe }
        val movedIssues = converted.filter { issueHomes[it.issueId] == universe }.map { item ->
            val parent = entriesById.getValue(item.entryId)
            SagaEntry(id = UUID.nameUUIDFromBytes("legacy-membership:${item.id}".toByteArray(Charsets.UTF_8)).toString(),
                sagaId = parent.sagaId, type = SagaEntryType.ISSUE, issueId = item.issueId, position = parent.position)
        }
        val sagaIds = (localEntries + movedIssues).map { it.sagaId }.toSet()
        val localIssues = issues.filter { issueHomes[it.id] == universe }
        val localSeries = series.filter { seriesHomes[it.id] == universe }
        if (!includeEmptyDc && universe == Universe.DC && localIssues.isEmpty() && localSeries.isEmpty()) {
            return@mapNotNull null
        }
        universe to copy(
            issues = localIssues,
            series = localSeries,
            sagas = sagas.filter { it.id in sagaIds || universe == Universe.MARVEL && it.id !in nonemptySagas },
            entries = localEntries + movedIssues,
            tracked = tracked.filter { entryHomes[it.entryId] == universe && issueHomes[it.issueId] == universe },
            events = events.filter { issueHomes[it.issueId] == universe },
            goals = if (universe == Universe.MARVEL) goals else emptyList(),
            preferences = BackupPreferences()
        )
    }.toMap()
}

internal fun validateUniverseBackup(data: UniverseBackup) {
    require(data.format == "PanelPath" && data.schemaVersion in 3..4 && data.appVersion.isNotBlank())
    Instant.parse(data.exportedAt)
    require((data.schemaVersion == 4) == (data.folders != null))
    data.folders?.let { backup ->
        val ids = hashSetOf<String>()
        val keys = hashSetOf<String>()
        backup.folders.forEach { row ->
            require(row.id.isNotBlank() && ids.add(row.id) && row.name == row.name.trim())
            require(folderNameError(row.name, emptyList()) == null)
            require(row.normalizedName == folderNameKey(row.name) && keys.add(row.normalizedName))
        }
    }
    require(data.universes.isNotEmpty() && data.universes.keys.all { it in Universe.entries })
    data.universes.forEach { (universe, rows) ->
        validateBackup(rows.copy(preferences = data.preferences))
        require(rows.issues.all { publisherUniverse(it.publisher)?.let { identified -> identified == universe } != false })
        require(rows.series.all { publisherUniverse(it.publisher)?.let { identified -> identified == universe } != false })
    }
}

internal fun UniverseBackup.summaryRows(): PanelBackup {
    val rows = universes.values
    return PanelBackup(appVersion = appVersion, exportedAt = exportedAt, preferences = preferences,
        issues = rows.flatMap { it.issues }, series = rows.flatMap { it.series },
        sagas = rows.flatMap { it.sagas }, entries = rows.flatMap { it.entries },
        tracked = rows.flatMap { it.tracked }, events = rows.flatMap { it.events }, goals = rows.flatMap { it.goals })
}
