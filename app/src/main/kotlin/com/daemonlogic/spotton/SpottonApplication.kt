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

/**
 * Holds the app-wide session controller and wipes keys when the app stays in the background
 * longer than the grace window.
 */
class SpottonApplication :
    Application(),
    DefaultLifecycleObserver {
    lateinit var sessionController: SessionController
        private set

    private val backgroundHandler = Handler(Looper.getMainLooper())
    private val backgroundWipeCheck = Runnable { sessionController.recheckBackgroundTimeout() }

    override fun onCreate() {
        super<Application>.onCreate()
        sessionController = SessionController(
            vault = SessionVault(),
            validator = BinanceSessionValidator(OkHttpTransport()),
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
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
