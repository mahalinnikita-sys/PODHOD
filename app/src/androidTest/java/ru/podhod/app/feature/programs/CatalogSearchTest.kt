package ru.podhod.app.feature.programs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.design.PodhodTheme
import ru.podhod.app.feature.screens.CatalogExerciseUi
import ru.podhod.app.feature.screens.ProgramsActions
import ru.podhod.app.feature.screens.ProgramsScreen
import ru.podhod.app.feature.screens.ProgramsUiState

@RunWith(AndroidJUnit4::class)
class CatalogSearchTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun compactSearchMatchesAllThreeFieldsAndCanBeCleared() {
        composeRule.setContent {
            PodhodTheme {
                ProgramsScreen(
                    state = ProgramsUiState(exercises = listOf(
                        CatalogExerciseUi(id = "press", name = "Жим", primaryMuscle = "Грудь", equipment = "Штанга"),
                        CatalogExerciseUi(id = "row", name = "Тяга", primaryMuscle = "Спина", equipment = "Блок"),
                    )),
                    templateExercises = emptyList(),
                    actions = ProgramsActions(),
                )
            }
        }
        composeRule.onNodeWithText("Упражнения").performClick()
        val search = composeRule.onNodeWithTag("exercise-catalog-search")
        val bounds = search.getUnclippedBoundsInRoot()
        assertTrue(bounds.bottom - bounds.top in 48.dp..52.dp)
        listOf("Жим", "Грудь", "Штанга").forEach { query ->
            search.performTextInput(query)
            composeRule.onNode(hasText("Жим") and !hasSetTextAction()).assertIsDisplayed()
            composeRule.onNodeWithText("Тяга").assertDoesNotExist()
            composeRule.onNodeWithContentDescription("Очистить поиск").performClick()
        }
        composeRule.onNodeWithText("Тяга").assertExists()
    }
}
