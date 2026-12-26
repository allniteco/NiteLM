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
        compose.onNodeWithText("Projects").performClick()
        compose.onNodeWithText("Search conversations").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        openHome()
        compose.onNodeWithTag("home-prompt").assertExists()
    }

    @Test fun drawerKeepsChatsFirstAndOpensAllOfThem() {
        val chats = conversations()
        openNavigation()
        listOf("All conversations", "Intelligence", "Customize appearance").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("Model Store").assertIsDisplayed()
        org.junit.Assume.assumeTrue("Only a phone with chats lists them", chats.isNotEmpty())
        compose.onNodeWithContentDescription("See all conversations").performClick()
        waitForText("Search conversations")
        compose.onNodeWithText("All projects").assertIsDisplayed()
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
        // The filter is there only when there is something to filter.
        if (conversations().any { it.bookmarked }) compose.onNodeWithText("Bookmarked").performClick().assertIsSelected()
        else compose.onNodeWithText("Bookmarked").assertDoesNotExist()
    }

    @Test fun drawerSettlesAfterReversalAndRespondsToFastSwipes() {
        openHome()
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
        compose.onNodeWithText("Projects").assertDoesNotExist()

        root.performTouchInput {
            val y = height * .38f
            swipe(Offset(width * .14f, y), Offset(width * .76f, y), durationMillis = 180)
        }
        compose.onNodeWithText("Projects").assertIsDisplayed()
        root.performTouchInput {
            val y = height * .38f
            swipe(Offset(width * .72f, y), Offset(width * .13f, y), durationMillis = 180)
        }
        compose.onNodeWithText("Projects").assertDoesNotExist()
    }

    @Test fun draftSurvivesBackgroundAndActivityRecreation() {
        val draft = "Lifecycle regression fixture"
        compose.onNode(hasSetTextAction()).performTextInput(draft)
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
        openHome()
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

    private fun vm() = androidx.lifecycle.ViewModelProvider(compose.activity)[com.allniteco.nitelm.core.NiteViewModel::class.java]

    /** It kept an old copy of the state: once off, no press turned it on again. */
    @Test fun webSearchTurnsOverWithEveryPress() {
        openHome()
        val before = vm().state.value.web
        compose.runOnUiThread { vm().setWeb(true) }
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Web search").fetchSemanticsNodes().isNotEmpty() }
        var expected = true
        repeat(7) {
            compose.onNodeWithContentDescription("Web search").performClick()
            expected = !expected
            check(vm().state.value.web == expected) { "press ${it + 1}" }
        }
        compose.runOnUiThread { vm().setWeb(before) }
    }

    @Test fun chatToolsStayOpenAndStillWhenSwiped() {
        openHome()
        compose.onNodeWithContentDescription("Chat tools").performClick()
        waitForText("Add a file")
        val list = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Add a file")))
        repeat(4) { list.performTouchInput { swipeUp(durationMillis = 80) }; list.performTouchInput { swipeDown(durationMillis = 80) } }
        compose.waitForIdle()
        val top = list.fetchSemanticsNode().boundsInWindow.top
        repeat(6) { list.performTouchInput { swipeUp(durationMillis = 60) } }
        compose.waitForIdle()
        check(list.fetchSemanticsNode().boundsInWindow.top == top) { "the sheet moved" }
    }

    @Test fun theGhostOpensAndLeavesATemporaryChat() {
        openHome()
        compose.onNodeWithContentDescription("Temporary chat").performClick()
        compose.onNodeWithText("stay out of your history", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("home-greeting").assertDoesNotExist()
        check(vm().state.value.temporary)
        compose.onNodeWithContentDescription("Leave temporary chat").performClick()
        compose.onNodeWithTag("home-greeting").assertIsDisplayed()
        compose.onNodeWithText("stay out of your history", substring = true).assertDoesNotExist()
        check(!vm().state.value.temporary)
    }

    @Test fun searchOpensFromTheHeaderAndCloses() {
        openHome()
        compose.onNodeWithContentDescription("Search chats").performClick()
        compose.onNodeWithText("Recents").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("zqxj no such chat")
        compose.onNodeWithText("No chats found").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close search").performClick()
        compose.onNodeWithTag("home-greeting").assertIsDisplayed()
        compose.onNodeWithText("Results").assertDoesNotExist()
    }

    private fun conversations(): List<com.allniteco.nitelm.core.Conversation> {
        val state = androidx.lifecycle.ViewModelProvider(compose.activity)[com.allniteco.nitelm.core.NiteViewModel::class.java].state
        compose.waitUntil(10_000) { state.value.ready }
        return state.value.conversations
    }

    /** NiteLM opens with the last chat, so a test that needs the home screen has to go there. */
    private fun openHome() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription("Temporary chat").fetchSemanticsNodes().isNotEmpty()
        }
        // The home screen offers a temporary chat in that place instead: a new one is already open.
        compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().firstOrNull()
            ?.let { compose.onNodeWithContentDescription("New conversation").performClick() }
        waitForTag("home-prompt")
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
