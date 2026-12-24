package com.daemonlogic.spotton

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.daemonlogic.spotton.domain.session.SessionValidationResult
import com.daemonlogic.spotton.domain.session.SessionValidator
import com.daemonlogic.spotton.storage.session.SessionVault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

open class TestSpottonApplication : SpottonApplication() {
    override fun createSessionController() =
        com.daemonlogic.spotton.storage.session.SessionController(
            vault = SessionVault(),
            validator = SessionValidator { _, _ -> SessionValidationResult(ok = true) },
        )
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestSpottonApplication::class)
class SpottonApplicationTest {
    private val owner: LifecycleOwner = object : LifecycleOwner {
        override val lifecycle: Lifecycle = LifecycleRegistry(this)
    }

    @Test
    fun `background beyond grace wipes session`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext() as SpottonApplication
        app.sessionController.unlock("key".toCharArray(), "secret".toCharArray())
        assertTrue(app.sessionController.isUnlocked)

        app.onStop(owner)
        assertTrue(
            app.sessionController.recheckBackgroundTimeout(
                nowMs = System.currentTimeMillis() + SessionVault.DEFAULT_BACKGROUND_GRACE_MS + 1000,
            ),
        )
        assertFalse(app.sessionController.isUnlocked)
    }

    @Test
    fun `foreground within grace keeps session`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext() as SpottonApplication
        app.sessionController.unlock("key".toCharArray(), "secret".toCharArray())
        assertTrue(app.sessionController.isUnlocked)

        app.onStop(owner)
        app.onStart(owner)
        assertFalse(
            app.sessionController.recheckBackgroundTimeout(
                nowMs = System.currentTimeMillis() + SessionVault.DEFAULT_BACKGROUND_GRACE_MS + 1000,
            ),
        )
        assertTrue(app.sessionController.isUnlocked)
    }
}
