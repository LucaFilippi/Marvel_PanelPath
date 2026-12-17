package com.lucafilippi.panelpath

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SeriesShortcutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun marvelJumpDoesNotOpenOrReadTheIssue() = checkJump(Universe.MARVEL)
    @Test fun dcJumpDoesNotOpenOrReadTheIssue() = checkJump(Universe.DC)

    private fun checkJump(universe: Universe) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, PanelDatabase::class.java).build()
        val series = SavedSeries(metronId = 1963, title = if (universe == Universe.MARVEL) "Amazing Spider-Man" else "Batman", issueCount = 120)
        val issues = (1..120).map { n ->
            SavedIssue(title = "Book $n", number = n.toString(), metronId = n, metronSeriesId = 1963,
                status = if (n == 120) ReadingStatus.WANT_TO_READ else ReadingStatus.COMPLETED,
                completedAt = n.toLong().takeIf { n < 120 })
        }
        runBlocking {
            db.withTransaction {
                db.sagas().insertSeries(series)
                issues.forEach { db.issues().insert(it) }
            }
        }
        val storage = UniverseStorage(app, "test", { db })
        val vm = PanelViewModel(app, universe, storage, ComicProviderManager(app) { app.resources })
        var opened = false
        compose.setContent {
            PanelTheme(universe) {
                SeriesV2Screen(vm, series.metronId, "", { opened = true }, { opened = true })
            }
        }
        val action = hasText(app.getString(R.string.series_go_next_unread))
        compose.waitUntil(15000) { compose.onAllNodes(action and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("#119").assertIsDisplayed()
        compose.onNode(hasText("#120") and !hasAnyAncestor(hasScrollAction())).assertIsDisplayed()
        compose.onNode(action).performClick()
        compose.waitForIdle()
        val card = compose.onNodeWithText("Book 120").assertIsDisplayed().fetchSemanticsNode()
        val list = compose.onNode(hasScrollAction()).fetchSemanticsNode()
        assertEquals(list.boundsInRoot.top, card.boundsInRoot.top, 2f)
        compose.onNode(action).assertIsDisplayed()
        assertFalse(opened)
        runBlocking {
            assertEquals(ReadingStatus.WANT_TO_READ, db.issues().byId(issues.last().id)?.status)
            db.issues().update(issues.last().copy(status = ReadingStatus.COMPLETED, completedAt = 120L))
        }
        val done = app.getString(R.string.series_completed)
        compose.waitUntil(10000) { compose.onAllNodesWithText(done).fetchSemanticsNodes().isNotEmpty() }
        runBlocking { db.issues().update(issues.last()) }
        compose.waitUntil(10000) { compose.onAllNodes(action and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("#120") and !hasAnyAncestor(hasScrollAction())).assertIsDisplayed()
        db.close()
    }
}
