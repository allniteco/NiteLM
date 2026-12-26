package com.allniteco.nitelm

import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun setupOpensModelStore() {
        val models = java.io.File(compose.activity.filesDir, "models").listFiles().orEmpty()
        org.junit.Assume.assumeTrue("Only a phone without a model offers one", models.none { it.extension == "gguf" })
        waitForText("Get a model")
        compose.onNodeWithText("Get a model").performClick()
        waitForText("AI Model Store")
        compose.onNodeWithText("AI Model Store").assertExists()
    }

    @Test fun opensSettingsAndAppearance() {
        openNavigation()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance", substring = false).performClick()
        listOf("Light", "Dark", "System").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Black").assertDoesNotExist()
    }

    @Test fun searchesSettingsByDescriptionAndClearsTheFilter() {
        openNavigation()
        compose.onNodeWithContentDescription("Settings").performClick()
        waitForText("Search settings")
        compose.onNodeWithText("Search settings").performTextInput("response preferences")
        compose.onNodeWithText("Personalization").assertIsDisplayed()
        compose.onNodeWithText("Appearance").assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear settings search").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
    }

    @Test fun opensModeSelector() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Choose mode").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Choose mode").performClick()
        listOf("Fast", "Balanced", "Think").forEach { waitForText(it) }
    }

    @Test fun newConversationReturnsFromHistory() {
        openNavigation()
        compose.onNodeWithText("All conversations").performClick()
        compose.onNodeWithText("Search conversations").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("New conversation").performClick()
        compose.onNodeWithTag("home-prompt").assertExists()
    }

    @Test fun opensChatTools() {
        compose.onNodeWithContentDescription("Chat tools").performClick()
        waitForText("Import a GGUF model")
        compose.onNodeWithText("Import a GGUF model").assertExists()
        compose.onNodeWithText("Manage local models").assertExists()
    }

    @Test fun opensDrawerSearchAndBookmarkFilter() {
        openNavigation()
        compose.onNodeWithContentDescription("Search drawer").performClick()
        waitForText("Find a conversation")
        compose.onNodeWithText("Find a conversation").performTextInput("unmatched-test-query")
        compose.onNodeWithText("No conversations found").assertIsDisplayed()
        compose.onNodeWithText("Bookmarked").performClick().assertIsSelected()
    }

    @Test fun drawerSettlesAfterReversalAndRespondsToFastSwipes() {
        waitForTag("home-prompt")
        val root = compose.onRoot()
        root.performTouchInput {
            val y = height * .38f
            down(Offset(width * .14f, y))
            advanceEventTime(120)
            moveTo(Offset(width * .50f, y))
            advanceEventTime(180)
            moveTo(Offset(width * .15f, y))
            advanceEventTime(100)
            up()
        }
        compose.onNodeWithText("All conversations").assertDoesNotExist()

        root.performTouchInput {
            val y = height * .38f
            swipe(Offset(width * .14f, y), Offset(width * .76f, y), durationMillis = 180)
        }
        compose.onNodeWithText("All conversations").assertIsDisplayed()
        root.performTouchInput {
            val y = height * .38f
            swipe(Offset(width * .72f, y), Offset(width * .13f, y), durationMillis = 180)
        }
        compose.onNodeWithText("All conversations").assertDoesNotExist()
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

    @Test fun nestedRoutesReturnThroughTheSameNavigationStack() {
        openNavigation()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance", substring = false).performClick()
        compose.onNodeWithText("Light").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Appearance", substring = false).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("home-prompt").assertIsDisplayed()
    }

    @Test fun homeComposerExpandsAboveTheKeyboardAndKeepsItsDraft() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Choose mode").fetchSemanticsNodes().isNotEmpty()
        }
        val bar = compose.onNodeWithTag("floating-composer")
        val idleBounds = bar.fetchSemanticsNode().boundsInRoot
        val input = compose.onNode(hasSetTextAction())
        input.performClick()
        input.assertIsFocused()
        compose.activityRule.scenario.onActivity { activity ->
            val ime = activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            activity.currentFocus?.let { ime.showSoftInput(it, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
        }
        compose.waitUntil(15_000) {
            val bounds = bar.fetchSemanticsNode().boundsInRoot
            bounds.bottom < idleBounds.bottom - 40f
        }
        compose.waitForIdle()
        val openBounds = bar.fetchSemanticsNode().boundsInRoot
        // Reference: narrower margins and a second row for the tools while the keyboard is up; the greeting stays.
        check(openBounds.width > idleBounds.width + 2f)
        check(openBounds.height > idleBounds.height + 2f)
        compose.onNodeWithTag("home-greeting").assertIsDisplayed()
        compose.onNodeWithTag("home-dock").assertDoesNotExist()
        val draft = "Keyboard geometry fixture"
        compose.onNode(hasSetTextAction()).performTextInput(draft)
        compose.onNode(hasSetTextAction() and hasText(draft)).assertIsDisplayed()
        val multiline = "$draft\nSecond line\nThird line"
        compose.onNode(hasSetTextAction()).performTextReplacement(multiline)
        compose.onNode(hasSetTextAction() and hasText(multiline)).assertIsDisplayed()
        check(bar.fetchSemanticsNode().boundsInRoot.height > openBounds.height)
    }

    @Test fun floatingDestinationsRetainTheDraftAndHomeBackStack() {
        waitForTag("home-prompt")
        compose.onNodeWithContentDescription("Chat tools").performClick()
        waitForText("Plan something")
        compose.onNodeWithText("Plan something").performClick()
        val draft = "Help me plan "
        compose.onNode(hasSetTextAction() and hasText(draft)).assertIsDisplayed()

        fun tab(label: String) = compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag("home-dock")))
        tab("Home").assertIsSelected()
        tab("Models").performClick()
        waitForText("AI Model Store")
        tab("Models").assertIsSelected()
        tab("More").performClick()
        waitForText("Search settings")
        // Settings has the whole screen: the dock stays with Home and Models.
        compose.onNodeWithTag("home-dock").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        tab("Home").assertIsSelected()
        compose.onNode(hasSetTextAction() and hasText(draft)).assertIsDisplayed()
    }

    private fun openNavigation() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Open navigation").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Open navigation").performClick()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
