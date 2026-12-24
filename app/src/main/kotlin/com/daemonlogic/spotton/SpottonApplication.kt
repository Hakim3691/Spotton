package com.daemonlogic.spotton

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.daemonlogic.spotton.binance.BinanceSessionValidator
import com.daemonlogic.spotton.binance.OkHttpTransport
import com.daemonlogic.spotton.storage.session.SessionController
import com.daemonlogic.spotton.storage.session.SessionVault
import com.daemonlogic.spotton.work.ScanSchedule
import com.daemonlogic.spotton.work.UniverseWorkScheduler

/**
 * Holds the app-wide session controller and wipes keys when the app stays in the background
 * longer than the grace window.
 */
@Suppress("SwallowedException")
open class SpottonApplication :
    Application(),
    androidx.work.Configuration.Provider,
    DefaultLifecycleObserver {
    override val workManagerConfiguration: androidx.work.Configuration =
        androidx.work.Configuration
            .Builder()
            .build()
    lateinit var sessionController: SessionController
        private set

    private val backgroundHandler = Handler(Looper.getMainLooper())
    private val backgroundWipeCheck = Runnable { sessionController.recheckBackgroundTimeout() }

    /** Creates the session controller. Override in tests to inject a fake validator. */
    open fun createSessionController(): SessionController =
        SessionController(
            vault = SessionVault(),
            validator = BinanceSessionValidator(OkHttpTransport()),
        )

    override fun onCreate() {
        super<Application>.onCreate()
        sessionController = createSessionController()
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        ScanSchedule.init(this)
        try {
            UniverseWorkScheduler.schedule(this)
        } catch (e: Exception) {
            // WorkManager may be unavailable in some test environments; scheduling is best-effort.
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        sessionController.onAppBackgrounded()
        backgroundHandler.removeCallbacks(backgroundWipeCheck)
        backgroundHandler.postDelayed(backgroundWipeCheck, SessionVault.DEFAULT_BACKGROUND_GRACE_MS + 100L)
    }

    override fun onStart(owner: LifecycleOwner) {
        backgroundHandler.removeCallbacks(backgroundWipeCheck)
        sessionController.onAppForegrounded()
    }
}
