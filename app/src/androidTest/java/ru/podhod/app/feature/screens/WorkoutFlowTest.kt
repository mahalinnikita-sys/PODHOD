package ru.podhod.app.feature.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.test.espresso.Espresso.pressBack
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.MainActivity
import ru.podhod.app.core.data.local.PodhodApplication
import ru.podhod.app.core.copy.CopyTone
import ru.podhod.app.core.copy.MessageFrequency
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore

@RunWith(AndroidJUnit4::class)
class WorkoutFlowTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Before fun clearDatabase() {
        composeRule.activityRule.scenario.onActivity { activity ->
            val app = activity.application as PodhodApplication
            runBlocking(Dispatchers.IO) {
                app.awaitRecovery()
                app.database.clearAllTables()
                app.settings.setDefaultRestSeconds(0)
            }
        }
    }

    @Test fun emptySetDraftCanLoseFocusAndChangeKindWithoutBeingSaved() {
        val app = composeRule.activity.application as PodhodApplication
        val exerciseId = runBlocking(Dispatchers.IO) {
            val sessionId = app.workouts.startFree()
            app.workouts.addExercise("Жим для проверки ввода", sessionId)
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("workout-weight-input").fetchSemanticsNodes().isNotEmpty()
        }

        val weight = composeRule.onNodeWithTag("workout-weight-input")
        val reps = composeRule.onNodeWithTag("workout-reps-input")
        val warmup = composeRule.onNodeWithTag("workout-kind-warmup")
        val work = composeRule.onNodeWithTag("workout-kind-work")
        val empty = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        work.assert(radio).assertIsSelected()
        warmup.assert(radio).assertIsNotSelected()
        val warmupSize = warmup.fetchSemanticsNode().size
        val workSize = work.fetchSemanticsNode().size
        weight.assertIsNotFocused().assert(empty)
        reps.assertIsNotFocused().assert(empty)

        weight.performTouchInput { click() }.assertIsFocused()
        composeRule.onNodeWithTag("workout-step-label").performTouchInput { click() }
        weight.assertIsNotFocused().assert(empty)

        weight.performTouchInput { click() }.assertIsFocused()
        warmup.performTouchInput { click() }.assertIsSelected()
        work.assertIsNotSelected()
        org.junit.Assert.assertEquals(warmupSize, warmup.fetchSemanticsNode().size)
        org.junit.Assert.assertEquals(workSize, work.fetchSemanticsNode().size)
        weight.assertIsNotFocused().assert(empty)
        reps.assert(empty)

        weight.performTouchInput { click() }.assertIsFocused()
        pressBack()
        weight.assertIsNotFocused().assert(empty)
        work.performTouchInput { click() }.assertIsSelected()
        org.junit.Assert.assertEquals("ACTIVE", runBlocking(Dispatchers.IO) { app.database.workoutSessionDao().getOpenSession()?.state })

        val context = composeRule.activity
        composeRule.onNodeWithContentDescription(context.getString(ru.podhod.app.R.string.set_weight_decrease_by, "2.5"))
            .performScrollTo().performClick()
        weight.assert(empty)
        composeRule.onNodeWithContentDescription(context.getString(ru.podhod.app.R.string.set_weight_increase_by, "2.5"))
            .performScrollTo().performClick()
        weight.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("2.5")))

        reps.performScrollTo().performTouchInput { click() }.assertIsFocused()
        reps.performImeAction()
        reps.assertIsNotFocused().assert(empty)
        composeRule.onNodeWithText(context.getString(ru.podhod.app.R.string.save_error_title)).assertDoesNotExist()
        composeRule.onNodeWithTag("record-current-set").performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(ru.podhod.app.R.string.set_input_invalid)).assertIsDisplayed()
        org.junit.Assert.assertTrue(runBlocking(Dispatchers.IO) { app.database.workoutTransactionDao().sets(exerciseId).isEmpty() })
    }

    @Test fun startsTheActualNextSessionFromToday() {
        val app = composeRule.activity.application as PodhodApplication
        val template = runBlocking(Dispatchers.IO) {
            val next = app.programs.createTemplate("Следующий план")
            val exercise = app.programs.createExercise("Тестовое упражнение")
            app.programs.addExerciseToTemplate(next, exercise)
            val sequence = app.programs.createSequence("Тестовая очередь", listOf(next))
            app.programs.activateSequence(sequence)
            next
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Следующий план").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Начать тренировку").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Тестовое упражнение").fetchSemanticsNodes().isNotEmpty()
        }
        val session = runBlocking(Dispatchers.IO) { app.database.workoutSessionDao().getOpenSession() }
        org.junit.Assert.assertEquals(template, session?.sourceTemplateId)
        org.junit.Assert.assertEquals("SEQUENCE", session?.launchKind)
    }

    @Test fun startRecordPauseResumeFinishAndOpenHistory() {
        composeRule.onNodeWithText("Начать тренировку").performClick()
        composeRule.onNodeWithText("Добавить упражнение").performClick()
        composeRule.onNodeWithText("Название упражнения").performTextInput("Жим лёжа")
        composeRule.onNodeWithText("Добавить упражнение").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Записать подход").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(3) { index ->
            composeRule.onNodeWithText("Рабочий").performClick()
            composeRule.onNodeWithTag("workout-weight-input").performScrollTo().performTextClearance()
            composeRule.onNodeWithTag("workout-weight-input").performTextInput((60 - index * 5).toString())
            composeRule.onNodeWithTag("workout-reps-input").performScrollTo().performTextClearance()
            composeRule.onNodeWithTag("workout-reps-input").performTextInput((8 + index).toString())
            composeRule.onNodeWithTag("record-current-set").performScrollTo().performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Рабочих: ${index + 1} · разминок: 0").fetchSemanticsNodes().isNotEmpty()
            }
        }
        // Intentional chronology: three working sets first, warm-up recorded after them.
        composeRule.onNodeWithText("Разминочный").performClick()
        composeRule.onNodeWithTag("workout-weight-input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("workout-weight-input").performTextInput("40")
        composeRule.onNodeWithTag("workout-reps-input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("workout-reps-input").performTextInput("10")
        composeRule.onNodeWithTag("record-current-set").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Рабочих: 3 · разминок: 1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Все подходы (4)").performScrollTo().performClick()
        composeRule.onNodeWithTag("set-row-WARMUP-1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("set-row-WORK-1").performScrollTo().assertIsDisplayed()
        assert(
            composeRule.onNodeWithTag("set-row-WARMUP-1").getUnclippedBoundsInRoot().top <
                composeRule.onNodeWithTag("set-row-WORK-1").getUnclippedBoundsInRoot().top,
        ) { "A warm-up recorded later must still be displayed before working sets." }

        composeRule.onNodeWithTag("edit-set-WORK-1").performScrollTo().performClick()
        composeRule.onNodeWithText("Разминочный").performClick()
        composeRule.onNodeWithTag("workout-weight-input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("workout-weight-input").performTextInput("62.5")
        composeRule.onNodeWithTag("workout-reps-input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("workout-reps-input").performTextInput("9")
        composeRule.onNodeWithText("Сохранить изменение").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Рабочих: 2 · разминок: 2").fetchSemanticsNodes().isNotEmpty()
        }
        assert(
            composeRule.onNodeWithTag("set-row-WARMUP-1").getUnclippedBoundsInRoot().top <
                composeRule.onNodeWithTag("set-row-WORK-1").getUnclippedBoundsInRoot().top,
        ) { "Changing a set kind must immediately move it to the warm-up section." }
        composeRule.onNodeWithTag("workout-pause-resume").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Тренировка приостановлена").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("workout-pause-resume").performClick()
        composeRule.onNodeWithContentDescription("Действия с тренировкой").performClick()
        composeRule.onNodeWithText("Завершить").performClick()
        composeRule.onNodeWithText("Завершить сейчас").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("today-history-open").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("today-history-open").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Записанные подходы")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Записанные подходы").assertIsDisplayed()
    }

    @Test
    fun resumingRestAndTimerCompletionShowSelectedToneMessages() {
        val app = composeRule.activity.application as PodhodApplication
        val settings = PodhodSettingsDataStore(composeRule.activity.applicationContext)
        runBlocking(Dispatchers.IO) {
            settings.setCopyTone(CopyTone.FIZRUK)
            settings.setMessageFrequency(MessageFrequency.OFTEN)
            val template = app.programs.createTemplate("G6 timer messages")
            val exercise = app.programs.createExercise("G6 timer exercise", restSec = 90)
            app.programs.addExerciseToTemplate(template, exercise, restSec = 90)
            app.programs.startTemplate(template)
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Записать подход").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("workout-weight-input").performScrollTo().performTextInput("40")
        composeRule.onNodeWithTag("workout-reps-input").performScrollTo().performTextInput("8")
        composeRule.onNodeWithTag("record-current-set").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Рабочих: 1 · разминок: 0")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("rest-timer-toggle").fetchSemanticsNodes().isNotEmpty() }
        composeRule.mainClock.advanceTimeBy(6_000)

        composeRule.onNodeWithTag("rest-timer-toggle").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Продолжить").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("rest-timer-toggle").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Пауза").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("rest-timer-toggle").assertTextEquals("Пауза")
        composeRule.waitUntil(8_000) {
            listOf(
                "Время отдохнуть.", "Отдых начат.", "Восстановись перед следующим подходом.",
                "Передышка положена. Я добрый сегодня.",
            ).any { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }
        composeRule.mainClock.advanceTimeBy(6_000)

        repeat(3) { composeRule.onNodeWithText("−30 с").performClick() }
        composeRule.waitUntil(8_000) {
            listOf(
                "Можно продолжать.", "Время отдыха истекло.", "Продолжай, когда будешь готов.",
                "Перекур окончен. Но без геройства.",
            ).any { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }
    }

}
