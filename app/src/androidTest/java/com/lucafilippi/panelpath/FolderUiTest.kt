package com.lucafilippi.panelpath

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FolderUiTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val databases = Universe.entries.associateWith {
        Room.inMemoryDatabaseBuilder(app, PanelDatabase::class.java).build()
    }
    private val storage = UniverseStorage(app, "test", databases::getValue)
    private val vm = PanelViewModel(app, Universe.MARVEL, storage, ComicProviderManager(app) { app.resources })
    private val book = FolderTarget(Universe.MARVEL, FolderKind.ISSUE, "same")
    private val other = book.copy(universe = Universe.DC)

    @After fun close() { databases.values.forEach { it.close() } }

    private fun waitFor(label: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun press(label: String) {
        waitFor(label)
        compose.onNodeWithText(label).performClick()
    }

    @Test fun checkboxesPreserveMixedMembershipAndAllowInlineCreation() {
        val partial = runBlocking {
            for ((home, db) in databases) db.issues().insert(SavedIssue(id = "same", title = home.label))
            storage.folders.saveName("Partial").also {
                storage.folders.change(setOf(book), mapOf(it.id to true))
            }
        }
        var open by mutableStateOf(true)
        compose.setContent {
            PanelTheme(Universe.MARVEL) {
                if (open) FolderSheet(vm, setOf(book, other), { open = false })
            }
        }
        waitFor("Partial")
        compose.onNodeWithText("Partial").assert(SemanticsMatcher.expectValue(
            SemanticsProperties.ToggleableState, ToggleableState.Indeterminate))
        press("Partial")
        press(app.getString(R.string.ui_cancel))
        compose.waitForIdle()
        assertEquals(setOf(book), runBlocking { storage.folders.index.first().byFolder[partial.id] })
        compose.runOnIdle { open = true }
        press(app.getString(R.string.folder_choose))
        compose.onNode(hasSetTextAction()).performTextInput("  Both  ")
        press(app.getString(R.string.folder_confirm))
        waitFor("Both")
        compose.onNodeWithText("Both").assertIsOn()
        press(app.getString(R.string.ui_save))
        compose.waitUntil(10000) { !open }
        val index = runBlocking { storage.folders.index.first() }
        assertEquals(setOf(book), index.byFolder[partial.id])
        assertEquals(setOf(book, other), index.byFolder[index.folders.single { it.name == "Both" }.id])
    }

    @Test fun portugueseFolderGalleryAndBulkPickerUseBothLibraries() {
        runBlocking {
            AppPreferences(app, databases.getValue(Universe.MARVEL)).update { it.copy(foldersView = true) }
            databases.getValue(Universe.MARVEL).sagas().insertSeries(SavedSeries(metronId = 12, title = "Run"))
            databases.getValue(Universe.DC).issues().insert(SavedIssue(id = "same", title = "Céu", number = "10"))
        }
        val pt = app.withPanelLanguage(PanelLanguage.PORTUGUESE)
        var id by mutableStateOf<String?>(null)
        var adding by mutableStateOf(false)
        var opened by mutableStateOf<FolderItem?>(null)
        compose.setContent {
            CompositionLocalProvider(LocalContext provides pt) {
                PanelTheme(Universe.MARVEL) {
                    if (id == null) LibraryV2Screen(vm, {}, {}, {}, {}, {}, {}, {}, { id = it })
                    else key(adding) {
                        FolderContents(vm, id, adding, { if (adding) adding = false else id = null },
                            { adding = true }, { opened = it })
                    }
                }
            }
        }
        waitFor("Sem pasta")
        press("+ Nova pasta")
        waitFor("Criar pasta")
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Arquivo")
        press("Criar")
        press("Adicionar conteúdo")
        waitFor("Céu")
        press("Selecionar todos os visíveis")
        press("Salvar")
        // The picker title and the folder button share the same label. Wait for the save callback.
        compose.waitUntil(15000) { !adding }
        waitFor("Adicionar conteúdo")
        press("Céu")
        compose.runOnIdle { assertEquals(other, opened?.target) }
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Arquivo")
        compose.onNodeWithText("Sem pasta").assertDoesNotExist()
        assertEquals(2, runBlocking { storage.folders.index.first().members.size })
    }
}
