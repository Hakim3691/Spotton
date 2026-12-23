package com.daemonlogic.spotton.ui.session

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import com.daemonlogic.spotton.storage.session.SessionPhase
import com.daemonlogic.spotton.ui.theme.SpottonTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1200dp-xhdpi")
class SessionKeyManagerScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Callbacks {
        var key: String? = null
        var secret: String? = null
        var toggleVisibility = 0
        var clearKey = 0
        var clearClipboard = 0
        var unlock = 0
        var lock = 0
    }

    private fun show(state: SessionUiState, callbacks: Callbacks = Callbacks()): Callbacks {
        composeRule.setContent {
            SpottonTheme {
                SessionKeyManagerScreen(
                    state = state,
                    onApiKeyChange = { callbacks.key = it },
                    onApiSecretChange = { callbacks.secret = it },
                    onToggleSecretVisible = { callbacks.toggleVisibility++ },
                    onClearApiKey = { callbacks.clearKey++ },
                    onClearClipboard = { callbacks.clearClipboard++ },
                    onUnlock = { callbacks.unlock++ },
                    onLock = { callbacks.lock++ },
                )
            }
        }
        return callbacks
    }

    @Test
    fun `locked state shows zero persistence copy and disabled cta`() {
        show(SessionUiState())

        composeRule.onNodeWithText("SESSION API KEY MANAGER (ZERO PERSISTENCE)").assertIsDisplayed()
        composeRule.onNodeWithText("LOCKED / NO KEY").assertIsDisplayed()
        composeRule.onNodeWithText(SessionUiState.MANDATE).assertIsDisplayed()
        composeRule.onNodeWithText("Binance API Key").assertIsDisplayed()
        composeRule.onNodeWithText("Binance API Secret").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock In-Memory Trade Session").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Session status: locked").assertIsDisplayed()
    }

    @Test
    fun `filled fields enable the unlock cta and click unlocks`() {
        val callbacks = show(SessionUiState(apiKey = "key-123", apiSecret = "secret-456"))

        composeRule.onNodeWithText("Unlock In-Memory Trade Session").assertIsEnabled().performClick()

        assertEquals(1, callbacks.unlock)
    }

    private fun assertSecretRenderedAs(expected: String) {
        composeRule.onNodeWithText("Binance API Secret").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(expected)),
        )
    }

    @Test
    fun `secret is masked by default and shown only when toggled`() {
        show(SessionUiState(apiKey = "key-123", apiSecret = "supersecret", secretVisible = false))
        assertSecretRenderedAs("•••••••••••")
    }

    @Test
    fun `secret is readable when visibility is toggled on`() {
        show(SessionUiState(apiKey = "key-123", apiSecret = "supersecret", secretVisible = true))
        assertSecretRenderedAs("supersecret")
    }

    @Test
    fun `eye toggle and clear key buttons call their callbacks`() {
        val callbacks = show(SessionUiState(apiKey = "key-123", apiSecret = "secret-456"))

        composeRule.onNodeWithContentDescription("Show API secret").performClick()
        composeRule.onNodeWithContentDescription("Clear API key").performClick()

        assertEquals(1, callbacks.toggleVisibility)
        assertEquals(1, callbacks.clearKey)
    }

    @Test
    fun `validating state disables the cta and shows the spinner`() {
        show(SessionUiState(apiKey = "key-123", apiSecret = "secret-456", phase = SessionPhase.VALIDATING))

        composeRule.onNodeWithText("Unlock In-Memory Trade Session").assertIsNotEnabled()
        composeRule.onNodeWithTag("unlockSpinner").assertIsDisplayed()
    }

    @Test
    fun `unlocked state shows badge, lock cta and hides inputs`() {
        val callbacks = show(SessionUiState(phase = SessionPhase.UNLOCKED))

        composeRule.onNodeWithText("SESSION UNLOCKED").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Session status: unlocked").assertIsDisplayed()
        composeRule.onNodeWithText("Lock & Wipe Keys").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Binance API Key").assertDoesNotExist()
        composeRule.onNodeWithText("Binance API Secret").assertDoesNotExist()
        assertEquals(1, callbacks.lock)
    }

    @Test
    fun `paper mode shows the default capital chip and runs without keys`() {
        show(SessionUiState(phase = SessionPhase.LOCKED, paperMode = true))

        composeRule.onNodeWithText("PAPER MODE ($100.00)").assertIsDisplayed()
        composeRule.onNodeWithText("Paper Mode runs without keys. Simulated capital: $100.00.").assertIsDisplayed()
        composeRule.onNodeWithText("LOCKED / NO KEY").assertIsDisplayed()
    }

    @Test
    fun `live mode chip reflects locked state`() {
        show(SessionUiState(phase = SessionPhase.LOCKED, paperMode = false))

        composeRule.onNodeWithText("LIVE MODE ($100.00 — LOCKED)").assertIsDisplayed()
    }

    @Test
    fun `clipboard warning offers a one tap clear`() {
        val callbacks = show(SessionUiState(apiKey = "key-123", clipboardWarning = true))

        composeRule.onNodeWithText(SessionUiState.CLIPBOARD_WARNING).assertIsDisplayed()
        composeRule.onNodeWithText("Clear clipboard").performClick()

        assertEquals(1, callbacks.clearClipboard)
        assertTrue(callbacks.key == null)
        assertFalse(callbacks.unlock > 0)
    }

    @Test
    fun `failure message is shown above the cta`() {
        show(SessionUiState(message = "Binance rejected the API Key or Secret."))

        composeRule.onNodeWithText("Binance rejected the API Key or Secret.").assertIsDisplayed()
    }

    @Test
    fun `next scan timestamp is rendered when provided`() {
        show(SessionUiState(nextScanAtMs = 1_700_000_000_000L))

        composeRule.onNodeWithText("Next scan:", substring = true).assertIsDisplayed()
    }

    @Test
    fun `next scan shows not scheduled when absent`() {
        show(SessionUiState())

        composeRule.onNodeWithText("Next scan: not scheduled").assertIsDisplayed()
    }
}
