package com.lucafilippi.panelpath

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class BetaOnboardingTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = app.createDeviceProtectedStorageContext()
        clearBetaState()
    }

    @After
    fun tearDown() = clearBetaState()

    private fun clearBetaState() {
        context.getSharedPreferences("beta_onboarding", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun firstRunRequiresConfirmationAndLanguageSurvivesReopening() {
        val firstRun = BetaPreferences(context)
        assertNull(firstRun.language)
        assertFalse(firstRun.tutorialFinished)
        assertEquals(PanelLanguage.PORTUGUESE, PanelLanguage.suggested(Locale.forLanguageTag("pt-PT")))
        assertEquals(PanelLanguage.ENGLISH, PanelLanguage.suggested(Locale.JAPAN))

        firstRun.chooseLanguage(PanelLanguage.PORTUGUESE)
        val reopened = BetaPreferences(context)
        assertEquals(PanelLanguage.PORTUGUESE, reopened.language)
        assertFalse(reopened.tutorialFinished)
        assertEquals("Idioma", context.withPanelLanguage(reopened.language!!).getString(R.string.language))

        reopened.finishTutorial()
        reopened.chooseLanguage(PanelLanguage.ENGLISH)
        val settings = BetaPreferences(context)
        assertEquals("Language", context.withPanelLanguage(settings.language!!).getString(R.string.language))
        assertTrue(settings.tutorialFinished)
    }

    @Test
    fun guidedStepsOpenExpectedDestinationsAndSupportGoingBack() {
        val destinations = generateSequence(TutorialStep.WELCOME) { it.next() }.map { it.route }.toList()
        assertEquals(listOf("home", "home", "library", "search", "library", "sagas", "dashboard", "backup", "home"), destinations)
        assertEquals(TutorialStep.BACKUP, TutorialStep.COMPLETE.previous())
        assertNull(TutorialStep.WELCOME.previous())
        assertNull(TutorialStep.COMPLETE.next())
    }
}
