package ru.podhod.app.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.MainActivity
import ru.podhod.app.core.data.local.PodhodApplication
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore
import ru.podhod.app.core.design.PodhodThemeOption

@RunWith(AndroidJUnit4::class)
class ThemeSettingsTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var settings: PodhodSettingsDataStore

    @Before
    fun resetSettingsAndWorkoutDatabase() {
        composeRule.activityRule.scenario.onActivity { activity ->
            val app = activity.application as PodhodApplication
            settings = PodhodSettingsDataStore(activity.applicationContext)
            runBlocking(Dispatchers.IO) {
                app.database.clearAllTables()
                settings.setTheme(PodhodThemeOption.QUIET_FOREST)
            }
        }
    }

    @Test
    fun themeSelectionPersistsAfterActivityRecreation() = runBlocking {
        composeRule.onNodeWithTag("main-tab-settings").performClick()
        composeRule.onNodeWithTag("theme_picker_toggle").performClick()
        composeRule.onNodeWithTag("theme_option_GRAPHITE").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { settings.theme.first() == PodhodThemeOption.GRAPHITE }
        }
        composeRule.activityRule.scenario.recreate()

        composeRule.onNodeWithTag("main-tab-settings").performClick()
        composeRule.onNodeWithTag("theme_picker_toggle").performClick()
        composeRule.onNodeWithTag("theme_option_GRAPHITE").performScrollTo().assertIsDisplayed().assertIsSelected()
        assertEquals(PodhodThemeOption.GRAPHITE, settings.theme.first())
    }

    @Test
    fun allAvailablePalettesAreAvailableAndSelectionsPersist() = runBlocking {
        composeRule.onNodeWithTag("main-tab-settings").performClick()

        PodhodThemeOption.entries.forEach { option ->
            composeRule.onNodeWithTag("theme_picker_toggle").performClick()
            val optionNode = composeRule.onNodeWithTag("theme_option_${option.name}")
            optionNode.performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitUntil(5_000) {
                runBlocking { settings.theme.first() == option }
            }
            assertEquals(option, settings.theme.first())
        }
    }

    @Test
    fun themeSelectionIsReadableFromANewSettingsStoreInstance() = runBlocking {
        settings.setTheme(PodhodThemeOption.GRAPHITE)
        val reopenedSettings = PodhodSettingsDataStore(composeRule.activity.applicationContext)

        assertEquals(PodhodThemeOption.GRAPHITE, reopenedSettings.theme.first())
    }

    @Test
    fun switchingThemeDuringWorkoutPreservesSessionAndRecordedSet() = runBlocking {
        composeRule.onNodeWithText("Начать тренировку").performClick()
        composeRule.onNodeWithText("Добавить упражнение").performClick()
        composeRule.onNodeWithText("Название упражнения").performTextInput("Жим лёжа")
        composeRule.onNodeWithText("Добавить упражнение").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("record-current-set").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("workout-weight-input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("workout-weight-input").performTextInput("60")
        composeRule.onNodeWithTag("workout-reps-input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("workout-reps-input").performTextInput("8")
        composeRule.onNodeWithTag("record-current-set").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("set-row-WORK-1").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("workout-pause-resume").performClick()
        composeRule.onNodeWithTag("main-tab-settings").performClick()
        composeRule.onNodeWithTag("theme_picker_toggle").performClick()
        composeRule.onNodeWithTag("theme_option_WARM_LIGHT").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { settings.theme.first() == PodhodThemeOption.WARM_LIGHT }
        }
        composeRule.onNodeWithText("Сегодня").performClick()

        composeRule.onNodeWithTag("workout-pause-resume").assertIsDisplayed()
        composeRule.onNodeWithTag("set-row-WORK-1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("60 кг × 8", substring = true).assertIsDisplayed()
        assertEquals(PodhodThemeOption.WARM_LIGHT, settings.theme.first())
    }
}
