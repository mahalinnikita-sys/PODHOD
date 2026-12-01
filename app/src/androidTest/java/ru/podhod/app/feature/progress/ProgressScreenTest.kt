package ru.podhod.app.feature.progress

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.design.PodhodTheme
import ru.podhod.app.feature.screens.ProgressActions
import ru.podhod.app.feature.screens.ProgressChartPoint
import ru.podhod.app.feature.screens.ProgressExerciseInSessionUi
import ru.podhod.app.feature.screens.ProgressExerciseSummary
import ru.podhod.app.feature.screens.ProgressPeriod
import ru.podhod.app.feature.screens.ProgressScreen
import ru.podhod.app.feature.screens.ProgressSessionDetail
import ru.podhod.app.feature.screens.ProgressSessionSummary
import ru.podhod.app.feature.screens.ProgressSetUi
import ru.podhod.app.feature.screens.ProgressUiState

@RunWith(AndroidJUnit4::class)
class ProgressScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun emptyHistoryAndExercisesShowHonestEmptyStates() {
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(state = ProgressUiState(), actions = ProgressActions())
            }
        }

        composeRule.onNodeWithTag("progress-empty-state").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Одна запись — точка отсчёта. Для тренда нужны новые фактические данные.").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("progress-tab-HISTORY").performClick()
        composeRule.onNodeWithTag("progress-history-empty").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("progress-tab-EXERCISES").performClick()
        composeRule.onNodeWithTag("progress-exercises-empty").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aSingleRecordedSessionShowsOnePointWithoutTrendLine() {
        val point = ProgressChartPoint(sessionId = "s1", dateLabel = "14 нояб.", value = 480f)
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(
                    state = ProgressUiState(
                        exercises = listOf(
                            ProgressExerciseSummary(
                                id = "bench",
                                name = "Жим лёжа",
                                measurementLabel = "Вес и повторы",
                                weightPoints = listOf(point),
                            ),
                        ),
                        selectedExerciseId = "bench",
                        sessions = listOf(session("s1")),
                    ),
                    actions = ProgressActions(),
                )
            }
        }

        composeRule.onNodeWithTag("progress-tab-EXERCISES").performClick()
        composeRule.onNodeWithTag("progress-chart-single-point").assertIsDisplayed()
        composeRule.onNodeWithText("Одна запись — точка отсчёта. Для тренда нужны новые фактические данные.").assertIsDisplayed()
        composeRule.onNodeWithTag("progress-metric-VOLUME").performClick()
        composeRule.onNodeWithTag("progress-chart-empty").assertIsDisplayed()
        composeRule.onNodeWithText("Для этого упражнения пока нет сопоставимых рабочих подходов за выбранный период.").assertIsDisplayed()
    }

    @Test
    fun choosingPeriodShowsAutomaticMetricChartWithoutSelectingWorkouts() {
        val points = listOf(
            ProgressChartPoint("s1", "14 нояб.", 60f),
            ProgressChartPoint("s2", "17 нояб.", 62.5f),
            ProgressChartPoint("s3", "18 нояб.", 65f),
        )
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(
                    state = ProgressUiState(
                        exercises = listOf(
                            ProgressExerciseSummary(
                                id = "bench",
                                name = "Жим лёжа",
                                measurementLabel = "Вес и повторы",
                                weightPoints = points,
                                repsPoints = points.mapIndexed { index, point -> point.copy(value = (8 + index).toFloat()) },
                                sessions = points.map { session(it.sessionId) },
                            ),
                        ),
                        selectedExerciseId = "bench",
                    ),
                    actions = ProgressActions(),
                )
            }
        }

        composeRule.onNodeWithTag("progress-period-THREE_MONTHS").performClick()
        composeRule.onNodeWithTag("progress-tab-EXERCISES").assertIsDisplayed()
        composeRule.onNodeWithTag("progress-chart").assertIsDisplayed()
        composeRule.onNodeWithTag("progress-metric-WEIGHT").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("progress-compare-s1").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("progress-compare-selected").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("progress-metric-REPS").performClick()
        composeRule.onNodeWithTag("progress-chart").assertIsDisplayed()
        composeRule.onNodeWithText("Максимум повторений в рабочем подходе").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun durationExerciseHasItsOwnMetricAndUnit() {
        val point = ProgressChartPoint(sessionId = "s-duration", dateLabel = "14 нояб.", value = 45f)
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(
                    state = ProgressUiState(
                        exercises = listOf(
                            ProgressExerciseSummary(
                                id = "plank",
                                name = "Планка",
                                measurementLabel = "Длительность",
                                bestDurationLabel = "45 с",
                                durationPoints = listOf(point),
                            ),
                        ),
                        selectedExerciseId = "plank",
                    ),
                    actions = ProgressActions(),
                )
            }
        }

        composeRule.onNodeWithTag("progress-tab-EXERCISES").performClick()
        composeRule.onNodeWithTag("progress-metric-DURATION").performClick()

        composeRule.onNodeWithText("Наибольшая длительность рабочего подхода: 45 с").assertIsDisplayed()
        composeRule.onNodeWithText("Длительность подхода").assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithText("Длительность, секунд").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Повторы при выбранном весе").fetchSemanticsNodes().size)
    }

    @Test
    fun innerSectionsNavigateBetweenOverviewHistoryAndExercises() {
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(state = ProgressUiState(), actions = ProgressActions())
            }
        }

        composeRule.onNodeWithTag("progress-tab-HISTORY").performClick()
        composeRule.onNodeWithTag("progress-history-search").assertIsDisplayed()
        composeRule.onNodeWithTag("progress-tab-EXERCISES").performClick()
        composeRule.onNodeWithTag("progress-exercises-empty").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("progress-tab-OVERVIEW").performClick()
        composeRule.onNodeWithTag("progress-empty-state").assertIsDisplayed()
    }

    @Test
    fun deleteSessionCallbackRunsOnlyAfterConfirmation() {
        var deleteCalls = 0
        val sessionId = "session-1"
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(
                    state = ProgressUiState(
                        selectedMonth = YearMonth.of(2026, 11),
                        sessions = listOf(session(sessionId)),
                        sessionDetail = ProgressSessionDetail(
                            id = sessionId,
                            dateLabel = "14 ноября 2026",
                            stateLabel = "Завершена",
                            exercises = listOf(
                                ProgressExerciseInSessionUi(
                                    name = "Жим лёжа",
                                    sets = listOf(ProgressSetUi("set-1", "Рабочий 1", "60 кг × 8", 60_000, 8)),
                                ),
                            ),
                        ),
                    ),
                    actions = ProgressActions(onDeleteSession = { deleteCalls++ }),
                )
            }
        }

        composeRule.onNodeWithTag("progress-tab-HISTORY").performClick()
        composeRule.onNodeWithTag("progress-session-row-$sessionId").performScrollTo().performClick()
        composeRule.onNodeWithTag("progress-delete-session").performScrollTo().performClick()
        assertEquals(0, deleteCalls)
        composeRule.onNodeWithTag("progress-delete-confirm").assertIsDisplayed().performClick()
        assertEquals(1, deleteCalls)
    }

    @Test
    fun historicalSetHasEditActionAndReportsValuesThroughCallback() {
        var edited: List<Any?>? = null
        val sessionId = "session-edit"
        composeRule.setContent {
            PodhodTheme {
                ProgressScreen(
                    state = ProgressUiState(
                        sessions = listOf(session(sessionId)),
                        sessionDetail = ProgressSessionDetail(
                            id = sessionId,
                            dateLabel = "14 ноября 2026",
                            stateLabel = "Завершена",
                            exercises = listOf(
                                ProgressExerciseInSessionUi(
                                    name = "Жим лёжа",
                                    sets = listOf(ProgressSetUi("set-edit", "Рабочий 1", "60 кг × 8", 60_000, 8)),
                                ),
                            ),
                        ),
                    ),
                    actions = ProgressActions(
                        onEditSet = { id, weight, reps, duration, kind ->
                            edited = listOf(id, weight, reps, duration, kind)
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("progress-tab-HISTORY").performClick()
        composeRule.onNodeWithTag("progress-session-row-$sessionId").performScrollTo().performClick()
        composeRule.onNodeWithTag("progress-edit-set-set-edit").performScrollTo().performClick()
        composeRule.onNodeWithTag("progress-edit-set-confirm").performClick()

        assertEquals(listOf("set-edit", 60_000, 8, null, "WORK"), edited)
    }

    private fun session(id: String) = ProgressSessionSummary(
        id = id,
        date = LocalDate.of(2026, 11, 14),
        dateLabel = "14 ноября 2026",
        stateLabel = "Завершена",
        exerciseSummary = "Жим лёжа",
        workSetCount = 3,
    )
}
