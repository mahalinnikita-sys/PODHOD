package ru.podhod.app.feature.programs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.design.PodhodTheme
import ru.podhod.app.feature.screens.ProgramSequenceEntryUi
import ru.podhod.app.feature.screens.ProgramSequenceUi
import ru.podhod.app.feature.screens.ProgramTemplateUi
import ru.podhod.app.feature.screens.TemplateExerciseUi
import ru.podhod.app.feature.screens.ProgramsActions
import ru.podhod.app.feature.screens.ProgramsScreen
import ru.podhod.app.feature.screens.ProgramsUiState

@RunWith(AndroidJUnit4::class)
class ProgramsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sequenceHasAccessibleMoveUpAndRemoveActions() {
        val moved = AtomicReference<Pair<String, Int>?>(null)
        val removed = AtomicReference<String?>(null)
        composeRule.setContent {
            PodhodTheme {
                ProgramsScreen(
                    state = sampleState(),
                    templateExercises = emptyList(),
                    actions = ProgramsActions(
                        onReorderSequenceEntry = { _, entryId, direction -> moved.set(entryId to direction) },
                        onRemoveTemplateFromSequence = { _, entryId -> removed.set(entryId) },
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Очередь").performClick()
        composeRule.onNodeWithTag("sequence-entry-entry-b-up").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("entry-b" to -1, moved.get())
        composeRule.onNodeWithTag("sequence-entry-entry-b-remove").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("entry-b", removed.get())
    }

    @Test
    fun editingTemplatePlanKeepsAndSavesItsDefaultWeight() {
        val savedWeight = AtomicReference<Int?>(null)
        composeRule.setContent {
            PodhodTheme {
                ProgramsScreen(
                    state = sampleState(),
                    templateExercises = listOf(
                        TemplateExerciseUi(
                            id = "template-exercise-a",
                            exerciseId = "exercise-a",
                            name = "Жим",
                            orderIndex = 0,
                            targetWorkSets = 3,
                            defaultWeightGrams = 60_000,
                        ),
                    ),
                    actions = ProgramsActions(
                        onUpdateTemplateExercise = { _, _, _, _, weight, _, _ -> savedWeight.set(weight) },
                    ),
                )
            }
        }

        composeRule.onNodeWithContentDescription("Действия · A · План").performClick()
        composeRule.onNodeWithText("Изменить").performClick()
        composeRule.onNodeWithText("Параметры").performScrollTo().performClick()
        composeRule.onNodeWithTag("template-target-weight").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Сохранить").performClick()
        assertEquals(60_000, savedWeight.get())
    }

    @Test
    fun queueCannotStartAnEmptyNextTemplateAndExplainsWhy() {
        val state = sampleState()
        val sequence = state.sequences.single()
        val emptyNext = sequence.entries.first().copy(hasExercises = false)
        composeRule.setContent {
            PodhodTheme {
                ProgramsScreen(
                    state = state.copy(sequences = listOf(sequence.copy(entries = listOf(emptyNext) + sequence.entries.drop(1)))),
                    templateExercises = emptyList(),
                    actions = ProgramsActions(),
                )
            }
        }

        composeRule.onNodeWithText("Очередь").performClick()
        composeRule.onNodeWithText("Начать следующую").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Добавь упражнения в этот шаблон, чтобы продолжить очередь.").assertIsDisplayed()
    }

    private fun sampleState() = ProgramsUiState(
        templates = listOf(
            ProgramTemplateUi(id = "template-a", name = "A · План"),
            ProgramTemplateUi(id = "template-b", name = "B · План"),
        ),
        sequences = listOf(
            ProgramSequenceUi(
                id = "sequence-1",
                title = "Моя очередь",
                entries = listOf(
                    ProgramSequenceEntryUi("template-a", "A · План", "entry-a"),
                    ProgramSequenceEntryUi("template-b", "B · План", "entry-b"),
                ),
                nextIndex = 0,
                isActive = true,
            ),
        ),
        activeSequenceId = "sequence-1",
        selectedTemplateId = "template-a",
    )
}
