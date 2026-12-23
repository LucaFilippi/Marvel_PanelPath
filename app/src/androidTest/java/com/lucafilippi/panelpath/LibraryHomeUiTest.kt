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

class LibraryHomeUiTest {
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

    @Test fun searchAndBulkSelectionKeepTheDefaultGridClear() {
        val db = databases.getValue(Universe.MARVEL)
        runBlocking {
            db.issues().insert(SavedIssue(title = "Lua", number = "10", series = "Órbita",
                isInPhysicalCollection = true))
            db.issues().insert(SavedIssue(title = "Sol", number = "2"))
        }
        val pt = app.withPanelLanguage(PanelLanguage.PORTUGUESE)
        var history = false
        compose.setContent {
            CompositionLocalProvider(LocalContext provides pt) {
                PanelTheme(Universe.MARVEL) { LibraryV2Screen(vm, {}, {}, {}, {}, {}, {}, { history = true }, {}) }
            }
        }
        waitFor("Lua")
        compose.onNodeWithText("Sol").assertIsDisplayed()
        compose.onNodeWithContentDescription("Selecionar Lua").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription("Buscar na biblioteca").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("orbita")
        compose.onNodeWithText("Sol").assertDoesNotExist()
        compose.onNodeWithText("Lua").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("#2")
        compose.onNodeWithText("Lua").assertDoesNotExist()
        compose.onNodeWithText("Sol").assertIsDisplayed()
        compose.onNodeWithContentDescription(pt.getString(R.string.ui_clear_search)).performClick()
        compose.onNodeWithContentDescription("Opções da biblioteca").performClick()
        waitFor("Selecionar vários itens")
        compose.onNodeWithText("Selecionar vários itens").performClick()
        compose.onNodeWithContentDescription("Selecionar Lua").performClick().assertIsOn()
        compose.onNodeWithContentDescription("Selecionar Sol").assertIsOff()
        compose.onNodeWithText("Limpar seleção").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Opções da biblioteca").performClick()
        compose.onNodeWithText(pt.getString(R.string.ui_reading_history)).performClick()
        compose.runOnIdle { assertTrue(history) }
    }

    @Test fun resumeOpensNextIssueAndFiltersCanBeRemoved() {
        val db = databases.getValue(Universe.DC)
        val dc = PanelViewModel(app, Universe.DC, storage, ComicProviderManager(app) { app.resources })
        val next = SavedIssue(title = "Midnight", number = "2", metronSeriesId = 1)
        runBlocking {
            db.sagas().insertSeries(SavedSeries(metronId = 1, title = "Night Shift", year = 2024, issueCount = 6))
            db.sagas().insertSeries(SavedSeries(metronId = 2, title = "Orbit", year = 2025, favorite = true))
            db.issues().insert(SavedIssue(title = "Dusk", number = "1", metronSeriesId = 1,
                status = ReadingStatus.COMPLETED, completedAt = 1))
            db.issues().insert(next)
            storage.folders.saveName("Midnight")
        }
        var opened: String? = null
        val en = app.withPanelLanguage(PanelLanguage.ENGLISH)
        compose.setContent {
            CompositionLocalProvider(LocalContext provides en) {
                PanelTheme(Universe.DC) { LibraryV2Screen(dc, {}, { opened = it }, {}, {}, {}, {}, {}, {}) }
            }
        }
        waitFor("Next: #2")
        compose.onNodeWithText("Next: #2").performClick()
        compose.runOnIdle { assertEquals(next.id, opened) }
        compose.onNodeWithContentDescription("Filters and sorting").performClick()
        compose.onNodeWithText("Series").performClick()
        compose.onNodeWithText("Apply").performClick()
        waitFor("2 series")
        compose.onNodeWithText("Next: #2").assertDoesNotExist()
        compose.onNodeWithText("Series").performClick()
        waitFor("Next: #2")
        assertEquals(next, runBlocking { db.issues().byId(next.id) })
    }
}
