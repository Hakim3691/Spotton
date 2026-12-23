package com.daemonlogic.spotton.model

import android.content.Context
import com.daemonlogic.spotton.ml.ModelStore
import java.io.File

/**
 * Persistent app-private storage roots for update-safe data.
 *
 * Everything here lives under filesDir or the databases directory. Nothing lives in cacheDir,
 * so an in-place update (which keeps filesDir and databases/) keeps the downloaded ONNX model,
 * the Room database, and the trade ledger. Android only wipes these when the user uninstalls
 * the app or selects Clear storage.
 */
object PersistentAppStorage {
    const val MODEL_SUBDIR: String = "models/chronos"
    const val DATABASE_NAME: String = "spotton.db"

    fun modelsDirectory(context: Context): File = File(context.filesDir, MODEL_SUBDIR)

    fun databaseFile(context: Context): File = context.getDatabasePath(DATABASE_NAME)

    fun createModelStore(context: Context): ModelStore = ModelStore(modelsDirectory(context))
}
