package com.allniteco.nitelm

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Test fun opensSettingsAndAppearance() {
        compose.waitUntil(10_000){compose.onAllNodesWithText("What would you like to explore?").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance",substring=false).performClick()
        compose.onNodeWithText("AMOLED black").assertExists()
    }
    @Test fun opensModeSelector() {
        compose.waitUntil(10_000){compose.onAllNodesWithContentDescription("Choose mode").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Choose mode").performClick()
        compose.onNodeWithText("Intelligence Mode",substring=false).assertExists()
    }
    @Test fun homeTabReturnsToStart() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("What would you like to explore?").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("History").performClick()
        compose.onNodeWithText("Search conversations").assertExists()
        compose.onNodeWithContentDescription("Home").performClick()
        compose.onNodeWithText("What would you like to explore?").assertExists()
    }
}
