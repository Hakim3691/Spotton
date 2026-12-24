package com.daemonlogic.spotton.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.daemonlogic.spotton.binance.BinanceUniverseClient
import com.daemonlogic.spotton.binance.OkHttpTransport
import com.daemonlogic.spotton.binance.UniverseSync
import com.daemonlogic.spotton.binance.WeightTracker
import com.daemonlogic.spotton.data.db.SpottonDatabaseProvider
import com.daemonlogic.spotton.data.repository.RoomUniverseRepository
import com.daemonlogic.spotton.domain.model.SpottonSettings

@Suppress("SwallowedException")
class UniverseSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val db = SpottonDatabaseProvider.create(applicationContext)
        val repository = RoomUniverseRepository(db.universeDao())
        val weightTracker = WeightTracker()
        val client = BinanceUniverseClient(OkHttpTransport(), weightTracker)
        val sync = UniverseSync(client, repository, SpottonSettings())
        sync.syncDaily()
        db.close()
        Result.success()
    } catch (e: Exception) {
        Result.retry()
    }
}
