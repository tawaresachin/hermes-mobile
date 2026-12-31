package com.hermes.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

/**
 * The unpaired landing surface: a full-screen gate that must offer the
 * connect CTA before any app feature is reachable.
 */
class HomeGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun firstTimeGateShowsConnectCta() {
        composeRule.setContent { FirstTimeLoginGate(onGoToSettings = {}) }
        composeRule.onNodeWithText("Welcome to Hermes").assertIsDisplayed()
        composeRule.onNodeWithText("Connect Server").assertIsDisplayed()
    }
}