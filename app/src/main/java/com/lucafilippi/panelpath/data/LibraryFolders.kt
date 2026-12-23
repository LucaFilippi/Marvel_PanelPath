package com.lucafilippi.panelpath.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

internal fun folderNameKey(name: String): String =
    Normalizer.normalize(name.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

internal enum class FolderNameError { EMPTY, LONG, DUPLICATE }

internal fun folderNameError(input: String, folders: List<LibraryFolder>, except: String? = null): FolderNameError? {
    val name = input.trim()
    val key = folderNameKey(name)
    return when {
        name.isBlank() -> FolderNameError.EMPTY
        name.codePointCount(0, name.length) > 60 -> FolderNameError.LONG
        folders.any { it.id != except && it.normalizedName == key } -> FolderNameError.DUPLICATE
        else -> null
    }
}

private fun alphabet(locale: Locale) = Collator.getInstance(locale).apply {
    strength = Collator.SECONDARY
    decomposition = Collator.CANONICAL_DECOMPOSITION
}

internal fun List<LibraryFolder>.alphabetical(locale: Locale): List<LibraryFolder> {
    val order = alphabet(locale)
    return sortedWith { a, b -> order.compare(a.name, b.name).takeIf { it != 0 } ?: a.id.compareTo(b.id) }
}

internal data class FolderIndex(val folders: List<LibraryFolder>, val members: List<FolderMember>) {
    val byFolder = members.groupBy { it.folderId }.mapValues { (_, rows) -> rows.mapTo(hashSetOf()) { it.target } }
    val organized = members.mapTo(hashSetOf()) { it.target }

    fun counts(targets: Set<FolderTarget>) = members.asSequence().filter { it.target in targets }
        .groupingBy { it.folderId }.eachCount()
}

internal data class FolderItem(
    val target: FolderTarget, val series: SavedSeries? = null, val issue: SavedIssue? = null,
    val parent: SavedSeries? = null, val completed: Int = 0
) {
    val title = series?.title ?: requireNotNull(issue).title
    val image get() = series?.image ?: issue?.image
    val group = series?.title ?: parent?.title ?: issue?.series?.ifBlank { null }
        ?: issue?.number?.takeIf { it.isNotBlank() }?.let { title.removeSuffix("#$it").trim() } ?: title
    private val searchable by lazy {
        listOf(group, title, issue?.series, issue?.number, issue?.number?.let { "#$it" }, "$group #${issue?.number.orEmpty()}")
            .filterNotNull().joinToString(" ").searchKey()
    }
    fun matches(key: String) = key.isBlank() || key in searchable
}

internal fun folderItems(home: Universe, series: List<SavedSeries>, issues: List<SavedIssue>,
    completed: List<CompletedCount>): List<FolderItem> {
    val parents = catalogSeriesIndex(series)
    val counts = completed.associate { it.seriesId to it.total }
    return series.map { row ->
        FolderItem(FolderTarget(home, FolderKind.SERIES, row.id), series = row,
            completed = row.catalogLinks().keys().sumOf { counts[it] ?: 0 })
    } + issues.map { row ->
        FolderItem(FolderTarget(home, FolderKind.ISSUE, row.id), issue = row, parent = parents[row.metronSeriesId])
    }
}

internal class FolderLibrary(val index: FolderIndex, val items: List<FolderItem>) {
    private val byTarget = items.associateBy { it.target }
    val unorganized = items.filter { item ->
        item.target !in index.organized && item.parent?.let {
            FolderTarget(item.target.universe, FolderKind.SERIES, it.id) in index.organized
        } != true
    }
    fun contents(id: String?) = if (id == null) unorganized else
        index.byFolder[id].orEmpty().mapNotNull(byTarget::get)
}

internal data class FolderPreview(val series: Int, val issues: Int, val covers: List<String?>)

internal fun preview(items: List<FolderItem>): FolderPreview {
    val series = items.count { it.series != null }
    val covers = items.asSequence().mapNotNull { it.image?.takeIf(String::isNotBlank) }.distinct().take(4).toList()
    val missing = items.count { it.image.isNullOrBlank() }
    return FolderPreview(series, items.size - series, covers + List(minOf(missing, 4 - covers.size)) { null })
}

private val numberParts = Regex("[0-9]+|[^0-9]+")
private fun naturalNumber(left: String, right: String): Int {
    val a = numberParts.findAll(left).iterator()
    val b = numberParts.findAll(right).iterator()
    while (a.hasNext() && b.hasNext()) {
        val x = a.next().value
        val y = b.next().value
        val result = if (x.first().isDigit() && y.first().isDigit()) {
            val one = x.trimStart('0')
            val two = y.trimStart('0')
            one.length.compareTo(two.length).takeIf { it != 0 } ?: one.compareTo(two)
        } else x.compareTo(y, ignoreCase = true)
        if (result != 0) return result
    }
    return a.hasNext().compareTo(b.hasNext())
}

internal fun List<FolderItem>.visibleItems(query: String, kind: FolderKind?, locale: Locale): List<FolderItem> {
    val key = query.searchKey()
    val order = alphabet(locale)
    return filter { (kind == null || it.target.kind == kind) && it.matches(key) }.sortedWith { a, b ->
        order.compare(a.group, b.group).takeIf { it != 0 }
            ?: a.target.kind.compareTo(b.target.kind).takeIf { it != 0 }
            ?: naturalNumber(a.issue?.number.orEmpty(), b.issue?.number.orEmpty()).takeIf { it != 0 }
            ?: order.compare(a.title, b.title).takeIf { it != 0 }
            ?: a.target.key.compareTo(b.target.key)
    }
}
