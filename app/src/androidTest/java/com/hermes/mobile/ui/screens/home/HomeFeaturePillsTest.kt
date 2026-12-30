package com.hermes.mobile.ui.screens.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.hermes.mobile.ui.theme.HermesMobileTheme
import org.junit.Rule
import org.junit.Test

/**
 * The home Features section folds Voice/Sessions/Terminal/Kanban into one
 * expandable block. This guards the toggle: collapsed shows only the header,
 * expanded reveals all four pills.
 */
class HomeFeaturePillsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun render() = composeRule.setContent {
        HermesMobileTheme(darkTheme = false) {
            HomeFeaturePills(
                onNavigateToVoice = {},
                onNavigateToSessions = {},
                onNavigateToTerminal = {},
                onNavigateToKanban = {}
            )
        }
    }

    @Test
    fun collapsedByDefault_expandRevealsAllFourPills() {
        render()

        // Collapsed: header present, pills absent.
        composeRule.onNodeWithText("Features").assertIsDisplayed()
        composeRule.onNodeWithText("Voice").assertDoesNotExist()
        composeRule.onNodeWithText("Kanban").assertDoesNotExist()

        // Expand via the header row.
        composeRule.onNodeWithText("Features").performClick()

        composeRule.onNodeWithText("Voice").assertIsDisplayed()
        composeRule.onNodeWithText("Sessions").assertIsDisplayed()
        composeRule.onNodeWithText("Terminal").assertIsDisplayed()
        composeRule.onNodeWithText("Kanban").assertIsDisplayed()
    }
}