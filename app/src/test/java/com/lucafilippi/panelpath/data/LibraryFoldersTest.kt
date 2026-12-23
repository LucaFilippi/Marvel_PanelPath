package com.lucafilippi.panelpath.data

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class LibraryFoldersTest {
    private val pt = Locale.forLanguageTag("pt-BR")

    @Test fun accentAwareOrderingValidationAndSearch() {
        val folders = listOf("zebra", "Árvore", "bola", "Echo #1 🌙").map { LibraryFolder(name = it) }
        assertEquals(listOf("Árvore", "bola", "Echo #1 🌙", "zebra"), folders.alphabetical(pt).map { it.name })
        assertEquals(FolderNameError.EMPTY, folderNameError("  ", folders))
        assertEquals(FolderNameError.DUPLICATE, folderNameError("  áRVORE ", folders))
        assertNull(folderNameError("ÁRVORE", folders, folders[1].id))
        assertNull(folderNameError("🌙".repeat(60), folders))
        assertEquals(FolderNameError.LONG, folderNameError("a".repeat(61), folders))
        assertTrue("arvore" in folders[1].name.searchKey())
    }

    @Test fun issueSortingAndFiltersUseParentAliasesAndNaturalNumbers() {
        val parent = SavedSeries(metronId = 5, gcdId = 40, title = "Máquina")
        val issues = listOf("10", "2", "1", "2B", "2A").map {
            SavedIssue(title = "Céu", number = it, metronSeriesId = ComicProvider.GCD.key(40))
        }
        val rows = folderItems(Universe.MARVEL, listOf(parent), issues, emptyList())
        assertEquals(listOf("1", "2", "2A", "2B", "10"),
            rows.visibleItems("MAQUINA", FolderKind.ISSUE, pt).map { it.issue!!.number })
        assertEquals(1, rows.visibleItems("#10", null, pt).size)
        assertEquals(5, rows.visibleItems("ceu", null, pt).size)
        assertEquals(parent, rows.visibleItems("", FolderKind.SERIES, pt).single().series)
        val parentOnly = FolderIndex(emptyList(), listOf(FolderMember("x", rows.first().target)))
        assertTrue(FolderLibrary(parentOnly, rows).unorganized.isEmpty())
    }

    @Test fun previewsCoverEmptySparseDuplicateAndMissingImages() {
        val issues = listOf("a", null, "b", "a", "c", "d", "e").map { SavedIssue(title = "Test", image = it) }
        val rows = folderItems(Universe.DC, emptyList(), issues, emptyList())
        assertEquals(emptyList<String>(), preview(emptyList()).covers)
        assertEquals(listOf("a"), preview(rows.take(1)).covers)
        assertEquals(listOf("a", null), preview(rows.take(2)).covers)
        assertEquals(listOf("a", "b", null), preview(rows.take(4)).covers)
        assertEquals(listOf("a", "b", "c", "d"), preview(rows).covers)
        assertEquals(7, preview(rows).issues)
    }

    @Test(timeout = 15000) fun largeLibraryUsesDirectLinksAndOnlyFourPreviewSlots() {
        val series = List(2000) { SavedSeries(id = "s$it", metronId = it + 1, title = "Run $it") }
        val issues = List(10000) { SavedIssue(id = "i$it", title = "Issue $it", number = "$it",
            image = "image-$it", metronSeriesId = it % 2000 + 1) }
        val items = folderItems(Universe.DC, series, issues, emptyList())
        val links = items.flatMap { listOf(FolderMember("a", it.target), FolderMember("b", it.target)) }
        val library = FolderLibrary(FolderIndex(emptyList(), links), items)
        assertTrue(library.unorganized.isEmpty())
        assertEquals(4, preview(library.contents("a")).covers.size)
        assertEquals(10000, library.contents("b").visibleItems("issue", FolderKind.ISSUE, pt).size)
    }
}
