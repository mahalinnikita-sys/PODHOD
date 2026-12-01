package ru.podhod.app.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.MainActivity
import ru.podhod.app.R
import ru.podhod.app.core.copy.CopyTone
import ru.podhod.app.core.copy.CopyEvent
import ru.podhod.app.core.copy.EmotionMessageCatalog
import ru.podhod.app.core.copy.MessageFrequency
import ru.podhod.app.core.data.local.PodhodApplication
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore

@RunWith(AndroidJUnit4::class)
class CopyToneSettingsTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var settings: PodhodSettingsDataStore

    @Before
    fun resetCopyPreferences() {
        settings = PodhodSettingsDataStore(composeRule.activity.applicationContext)
        val app = composeRule.activity.application as PodhodApplication
        runBlocking(Dispatchers.IO) {
            app.database.clearAllTables()
            settings.setCopyTone(CopyTone.FRIENDLY)
            settings.setMessageFrequency(MessageFrequency.USUAL)
        }
    }

    @Test
    fun toneAndFrequencySelectionsPersistAcrossActivityRecreation() = runBlocking {
        composeRule.onNodeWithTag("main-tab-settings").performClick()
        composeRule.onNodeWithTag("settings-tone-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("copy-tone-fizruk").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings-frequency-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("message-frequency-often").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { settings.copyTone.first() == CopyTone.FIZRUK && settings.messageFrequency.first() == MessageFrequency.OFTEN }
        }
        composeRule.onNodeWithTag("copy-live-preview-message")
            .performScrollTo()
            .assertTextContains(EmotionMessageCatalog.message(CopyEvent.SET_RECORDED, CopyTone.FIZRUK))
        composeRule.onNodeWithTag("copy-live-preview-frequency")
            .performScrollTo()
            .assertTextContains(composeRule.activity.getString(R.string.copy_frequency_description_often))

        composeRule.activityRule.scenario.recreate()
        composeRule.onNodeWithTag("main-tab-settings").performClick()
        composeRule.onNodeWithTag("settings-tone-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("copy-tone-fizruk").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("settings-frequency-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("message-frequency-often").performScrollTo().assertIsSelected()
        assertEquals(CopyTone.FIZRUK, settings.copyTone.first())
        assertEquals(MessageFrequency.OFTEN, settings.messageFrequency.first())
    }

    @Test
    fun livePreviewShowsTheSelectedToneAndFrequencyImmediately(): Unit = runBlocking {
        composeRule.onNodeWithTag("main-tab-settings").performClick()
        composeRule.onNodeWithTag("settings-tone-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("copy-tone-serious").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings-frequency-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("message-frequency-rare").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { settings.copyTone.first() == CopyTone.SERIOUS && settings.messageFrequency.first() == MessageFrequency.RARE }
        }
        composeRule.onNodeWithTag("copy-live-preview-message")
            .performScrollTo()
            .assertTextContains(EmotionMessageCatalog.message(CopyEvent.WORKOUT_COMPLETE, CopyTone.SERIOUS))
        composeRule.onNodeWithTag("copy-live-preview-frequency")
            .performScrollTo()
            .assertTextContains(composeRule.activity.getString(R.string.copy_frequency_description_rare))

        composeRule.onNodeWithTag("message-frequency-off").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { runBlocking { settings.messageFrequency.first() == MessageFrequency.OFF } }
        composeRule.onNodeWithTag("copy-live-preview-message")
            .performScrollTo()
            .assertTextContains(composeRule.activity.getString(R.string.settings_copy_disabled_preview))
        composeRule.onNodeWithTag("copy-live-preview-frequency")
            .performScrollTo()
            .assertTextContains(composeRule.activity.getString(R.string.copy_frequency_description_off))
        Unit
    }

    @Test
    fun frequentFizrukMessageAppearsOnlyAfterSuccessfulWorkoutStart(): Unit = runBlocking {
        settings.setCopyTone(CopyTone.FIZRUK)
        settings.setMessageFrequency(MessageFrequency.OFTEN)
        composeRule.onNodeWithTag("main-tab-today").performClick()
        composeRule.onNodeWithText("Начать тренировку").performClick()
        composeRule.waitUntil(5_000) {
            EmotionMessageCatalog.options(CopyEvent.WORKOUT_START, CopyTone.FIZRUK)
                .any { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }
        composeRule.onNodeWithText("Отменить тренировку").performScrollTo().performClick()
        composeRule.onNodeWithText("Начать тренировку").assertIsDisplayed()
        Unit
    }

    @Test
    fun repeatedSetMessagesRotateThroughVariantsWithoutConsecutiveDuplicates() = runBlocking {
        val options = EmotionMessageCatalog.options(CopyEvent.SET_RECORDED, CopyTone.FRIENDLY)
        val shown = List(options.size) { settings.nextEmotionMessage(CopyEvent.SET_RECORDED, CopyTone.FRIENDLY) }
        assertEquals(options.size, shown.toSet().size)
        val next = settings.nextEmotionMessage(CopyEvent.SET_RECORDED, CopyTone.FRIENDLY)
        assertNotEquals(shown.last(), next)
    }
}
