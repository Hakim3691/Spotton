package com.daemonlogic.spotton.ui.session

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.daemonlogic.spotton.domain.session.SessionValidationFailure
import com.daemonlogic.spotton.domain.session.SessionValidationResult
import com.daemonlogic.spotton.domain.session.SessionValidator
import com.daemonlogic.spotton.storage.session.SessionController
import com.daemonlogic.spotton.storage.session.SessionPhase
import com.daemonlogic.spotton.storage.session.SessionVault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SessionViewModelTest {
    private lateinit var app: Application
    private lateinit var vault: SessionVault
    private lateinit var controller: SessionController

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        vault = SessionVault()
        val validator = SessionValidator { _, _ ->
            SessionValidationResult(ok = true, clockOffsetMs = 120L, recvWindowMs = 5_120L, canTrade = true, spotPermission = true)
        }
        controller = SessionController(vault, validator)
    }

    @Test
    fun `paste detection sets clipboard warning`() {
        val vm = SessionViewModel(app, controller)
        vm.onApiKeyChange("short")
        assertFalse(vm.state.value.clipboardWarning)
        vm.onApiKeyChange("a".repeat(20))
        assertTrue(vm.state.value.clipboardWarning)
    }

    @Test
    fun `secret paste detection sets clipboard warning`() {
        val vm = SessionViewModel(app, controller)
        vm.onApiSecretChange("b".repeat(20))
        assertTrue(vm.state.value.clipboardWarning)
    }

    @Test
    fun `clear clipboard clears warning`() {
        val vm = SessionViewModel(app, controller)
        vm.onApiKeyChange("a".repeat(20))
        vm.onClearClipboard()
        assertFalse(vm.state.value.clipboardWarning)
    }

    @Test
    fun `clear api key empties buffer`() {
        val vm = SessionViewModel(app, controller)
        vm.onApiKeyChange("key-123")
        vm.onClearApiKey()
        assertEquals("", vm.state.value.apiKey)
    }

    @Test
    fun `unlock clears ui buffers`() = runBlocking {
        val vm = SessionViewModel(app, controller)
        vm.onApiKeyChange("key-123")
        vm.onApiSecretChange("secret-456")
        vm.onUnlock()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(SessionPhase.UNLOCKED, vm.state.value.phase)
        assertEquals("", vm.state.value.apiKey)
        assertEquals("", vm.state.value.apiSecret)
        assertFalse(vm.state.value.clipboardWarning)
    }

    @Test
    fun `unlock failure keeps buffers and reports message`() = runBlocking {
        val failingVault = SessionVault()
        val failingController = SessionController(
            failingVault,
            SessionValidator { _, _ ->
                SessionValidationResult(ok = false, failure = SessionValidationFailure.INVALID_KEY)
            },
        )
        val vm = SessionViewModel(app, failingController)
        vm.onApiKeyChange("key-123")
        vm.onApiSecretChange("secret-456")
        vm.onUnlock()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(SessionPhase.LOCKED, vm.state.value.phase)
        assertEquals("Binance rejected the API Key or Secret.", vm.state.value.message)
    }
}
