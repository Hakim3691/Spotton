package com.daemonlogic.spotton.model

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PersistentAppStorageTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `model directory lives under filesDir and never cacheDir`() {
        val filesDir = context.filesDir.canonicalPath
        val cacheDir = context.cacheDir.canonicalPath
        val modelsDir = PersistentAppStorage.modelsDirectory(context).canonicalPath

        assertTrue(modelsDir.startsWith(filesDir))
        assertFalse(modelsDir.startsWith(cacheDir))
        assertTrue(modelsDir.endsWith("models/chronos"))
    }

    @Test
    fun `database file lives in app-private databases storage, not cache`() {
        val dataDir = context.dataDir.canonicalPath
        val cacheDir = context.cacheDir.canonicalPath
        val databaseFile = PersistentAppStorage.databaseFile(context).canonicalPath

        assertTrue(databaseFile.startsWith(dataDir))
        assertFalse(databaseFile.startsWith(cacheDir))
        assertTrue(databaseFile.endsWith("databases/spotton.db"))
    }
}
