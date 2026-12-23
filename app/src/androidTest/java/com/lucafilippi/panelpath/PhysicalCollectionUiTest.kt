package com.lucafilippi.panelpath

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PhysicalCollectionUiTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val databases = Universe.entries.associateWith {
        Room.inMemoryDatabaseBuilder(app, PanelDatabase::class.java).build()
    }
    private val storage = UniverseStorage(app, "test", databases::getValue)
    private val vm = PanelViewModel(app, Universe.MARVEL, storage, ComicProviderManager(app) { app.resources })

    @After fun close() { databases.values.forEach { it.close() } }

    private fun waitFor(label: String) {
        compose.waitUntil(20000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun filterCountsPhysicalCopiesAndSupportsRemovingOneWithoutChangingItsStatus() {
        val db = databases.getValue(Universe.MARVEL)
        val book = SavedIssue(title = "Lua", status = ReadingStatus.READING, isInPhysicalCollection = true)
        runBlocking {
            db.issues().insert(book)
            db.issues().insert(SavedIssue(title = "Sol"))
        }
        val pt = app.withPanelLanguage(PanelLanguage.PORTUGUESE)
        compose.setContent {
            CompositionLocalProvider(LocalContext provides pt) {
                PanelTheme(Universe.MARVEL) { LibraryV2Screen(vm, {}, {}, {}, {}, {}, {}, {}, {}) }
            }
        }
        waitFor("Minha biblioteca")
        compose.onNodeWithContentDescription("Filtros e ordenação").performClick()
        waitFor("Coleção física")
        compose.onNodeWithText("Coleção física").performClick()
        compose.onNodeWithText("Aplicar").performClick()
        waitFor("1 edição física")
        compose.onNodeWithText("Sol").assertDoesNotExist()
        val toggle = hasContentDescription("Coleção física · Lua")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(toggle)
        compose.onNode(toggle).assertIsOn().performClick()
        waitFor("Nenhuma edição física aqui. Use “Na coleção” em uma edição para marcar seu exemplar.")
        assertEquals(book.copy(isInPhysicalCollection = false), runBlocking { db.issues().byId(book.id) })
    }

    @Test fun detailChipIsIndependentAndReversible() {
        var owned by mutableStateOf(false)
        compose.setContent {
            PanelTheme(Universe.DC) { CollectionChip(owned) { owned = !owned } }
        }
        val toggle = compose.onNodeWithText(app.getString(R.string.in_collection))
        toggle.assertIsNotSelected().performClick()
        toggle.assertIsSelected().performClick()
        toggle.assertIsNotSelected()
    }
}
