package ru.podhod.app.feature.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.MainActivity

@RunWith(AndroidJUnit4::class)
class PodhodNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun eachMainTabOpensItsSection() {
        val sections = listOf(
            "progress" to "progress-screen-title",
            "program" to null,
            "settings" to "Оформление",
        )

        sections.forEach { (route, placeholder) ->
            composeRule.onNodeWithTag("main-tab-$route").performClick()
            if (route == "program") {
                composeRule.onNodeWithTag("program-screen-title").assertIsDisplayed()
            } else if (route == "progress") {
                composeRule.onNodeWithTag(checkNotNull(placeholder)).assertIsDisplayed()
            } else {
                composeRule.onNodeWithText(checkNotNull(placeholder)).assertIsDisplayed()
            }
        }
        composeRule.onNodeWithTag("main-tab-today").performClick()
        composeRule.onNodeWithTag("main-tab-today").assertIsDisplayed()
    }
}
