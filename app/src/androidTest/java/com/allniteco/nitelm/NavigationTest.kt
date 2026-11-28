package com.allniteco.nitelm

import androidx.compose.ui.test.*
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun opensSettingsAndAppearance() {
        openNavigation()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance", substring = false).performClick()
        listOf("Light", "Dark", "Black", "System").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test fun opensModeSelector() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Choose mode").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Choose mode").performClick()
        compose.onNodeWithText("Intelligence mode").assertExists()
    }

    @Test fun newConversationReturnsFromHistory() {
        openNavigation()
        compose.onNodeWithText("All conversations").performClick()
        compose.onNodeWithText("Search conversations").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("New conversation").performClick()
        compose.onNodeWithText("What would you like to explore?").assertExists()
    }

    @Test fun opensAttachmentActions() {
        compose.onNodeWithContentDescription("Attachments and tools").performClick()
        compose.onNodeWithText("Choose a file").assertExists()
        compose.onNodeWithText("Manage local models").assertExists()
    }

    @Test fun opensDrawerSearchAndBookmarkFilter() {
        openNavigation()
        compose.onNodeWithContentDescription("Search drawer").performClick()
        compose.onNodeWithText("Find a conversation").performTextInput("unmatched-test-query")
        compose.onNodeWithText("No conversations found").assertIsDisplayed()
        compose.onNodeWithText("Bookmarked").performClick().assertIsSelected()
    }

    @Test fun draftSurvivesBackgroundAndActivityRecreation() {
        val draft = "Lifecycle regression fixture"
        compose.onNodeWithText("Ask NiteLM").performTextInput(draft)
        val input = compose.onNode(hasSetTextAction() and hasText(draft))
        input.assertExists()
        val scenario = compose.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        input.assertExists()
        scenario.recreate()
        input.assertExists()
    }

    private fun openNavigation() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Open navigation").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Open navigation").performClick()
    }
}
