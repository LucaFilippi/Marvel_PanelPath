package com.lucafilippi.panelpath

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.lucafilippi.panelpath.data.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DetailedRatingCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun wrappedFiltersByYearAndOpensTheRatedIssue() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val first = SavedIssue(id = "a", title = "One", artworkRating = 2, coverRating = 5)
        val second = SavedIssue(id = "b", title = "Two", coverRating = 4)
        var opened: String? = null
        compose.setContent {
            PanelTheme(Universe.DC) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RatingsWrapped(listOf(first, second), emptyList(),
                        listOf(ReadingEvent(id = "e", issueId = "a", readMonth = "2025-12")), { opened = it }, {})
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.ratings_all_time), substring = true).performClick()
        compose.onNodeWithText("2025").performClick()
        compose.onNodeWithText(app.getString(R.string.ratings_scope)).assertIsDisplayed()
        compose.onNodeWithText("Two").assertDoesNotExist()
        compose.onAllNodesWithText("One")[0].performScrollTo().performClick()
        compose.runOnIdle { assertEquals("a", opened) }
    }

    @Test fun labelsAndAccessibleButtonsAllowIndependentChanges() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val strings = app.resources
        assertEquals(listOf("Overall", "Story", "Interior Art", "Cover Art"),
            RatingCategory.entries.map { it.label(app.withPanelLanguage(PanelLanguage.ENGLISH).resources) })
        assertEquals(listOf("Geral", "Roteiro", "Arte interna", "Capa"),
            RatingCategory.entries.map { it.label(app.withPanelLanguage(PanelLanguage.PORTUGUESE).resources) })
        val issue = mutableStateOf(SavedIssue(title = "Test", coverVariant = "Variant A"))
        compose.setContent {
            PanelTheme(Universe.MARVEL) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DetailedRatingCard(issue.value) { category, score ->
                        issue.value = when (category) {
                            RatingCategory.COVER -> issue.value.copy(coverRating = score)
                            RatingCategory.INTERIOR -> issue.value.copy(artworkRating = score)
                            else -> error("Unexpected rating")
                        }
                    }
                }
            }
        }
        fun press(category: RatingCategory, text: String) {
            compose.onNodeWithContentDescription("${category.label(strings)} · $text").performScrollTo().performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithText("Variant A").assertIsDisplayed()
        press(RatingCategory.COVER, strings.getString(R.string.ui_stars, 5))
        assertEquals(listOf(null, null, null, 5), RatingCategory.entries.map(issue.value::score))
        press(RatingCategory.INTERIOR, strings.getString(R.string.ui_stars, 3))
        assertEquals(listOf(null, null, 3, 5), RatingCategory.entries.map(issue.value::score))
        press(RatingCategory.COVER, strings.getString(R.string.ui_clear_rating))
        assertEquals(listOf(null, null, 3, null), RatingCategory.entries.map(issue.value::score))
    }
}
