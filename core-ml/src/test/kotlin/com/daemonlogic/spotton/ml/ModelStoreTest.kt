package com.daemonlogic.spotton.ml

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.security.MessageDigest

class ModelStoreTest {
    @TempDir
    lateinit var tempDir: Path

    private val v1Bytes = "chronos3-mini-v1-payload-0123456789".toByteArray()
    private val v2Bytes = "chronos3-mini-v2-payload-9876543210-longer".toByteArray()

    private class FakeDownloader(
        private val payload: ByteArray,
        private val failWith: IOException? = null,
    ) : ModelDownloader {
        var calls: Int = 0
        var bytesSent: Long = 0L

        override fun download(url: String, target: File) {
            calls++
            if (failWith != null) throw failWith
            target.writeBytes(payload)
            bytesSent += payload.size
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun spec(
        bytes: ByteArray,
        fileName: String = ModelArtifacts.FILE_NAME,
        size: Long = bytes.size.toLong(),
        sha: String = sha256(bytes),
    ): ModelSpec = ModelSpec(fileName = fileName, downloadUrl = "https://example.invalid/model", sizeBytes = size, sha256 = sha)

    private fun modelsDir(): File = File(tempDir.toFile(), "models/chronos")

    private fun listNames(): List<String> =
        modelsDir()
            .listFiles()
            ?.map { it.name }
            ?.sorted()
            .orEmpty()

    @Test
    fun `missing model triggers one download and succeeds`() {
        val downloader = FakeDownloader(v1Bytes)
        val store = ModelStore(modelsDir(), downloader, spec(v1Bytes))

        val result = store.mount()

        assertTrue(result is ModelMountResult.Ready)
        result as ModelMountResult.Ready
        assertTrue(result.downloaded)
        assertEquals(v1Bytes.size.toLong(), result.downloadedBytes)
        assertEquals(1, downloader.calls)
        assertArrayEquals(v1Bytes, result.file.readBytes())
        assertEquals(listOf(ModelArtifacts.FILE_NAME), listNames())
    }

    @Test
    fun `verified model is reused on mount with zero downloads`() {
        val first = FakeDownloader(v1Bytes)
        val spec = spec(v1Bytes)
        val dir = modelsDir()
        ModelStore(dir, first, spec).mount()
        val installed = File(dir, ModelArtifacts.FILE_NAME)
        val modifiedBefore = installed.lastModified()
        val bytesBefore = installed.readBytes()

        // A new ModelStore instance simulates the next app process after an in-place update.
        val second = FakeDownloader(v1Bytes)
        val result = ModelStore(dir, second, spec).mount()

        assertTrue(result is ModelMountResult.Ready)
        result as ModelMountResult.Ready
        assertFalse(result.downloaded)
        assertEquals(0L, result.downloadedBytes)
        assertEquals(0, second.calls)
        assertEquals(0L, second.bytesSent)
        assertEquals(modifiedBefore, installed.lastModified())
        assertArrayEquals(bytesBefore, installed.readBytes())
    }

    @Test
    fun `same size but different bytes is redownloaded because sha256 is checked`() {
        val dir = modelsDir()
        dir.mkdirs()
        val corrupt = ByteArray(v1Bytes.size) { 'x'.code.toByte() }
        File(dir, ModelArtifacts.FILE_NAME).writeBytes(corrupt)
        val downloader = FakeDownloader(v1Bytes)

        val result = ModelStore(dir, downloader, spec(v1Bytes)).mount()

        assertTrue(result is ModelMountResult.Ready)
        result as ModelMountResult.Ready
        assertTrue(result.downloaded)
        assertEquals(1, downloader.calls)
        assertArrayEquals(v1Bytes, result.file.readBytes())
    }

    @Test
    fun `truncated model is redownloaded`() {
        val dir = modelsDir()
        dir.mkdirs()
        File(dir, ModelArtifacts.FILE_NAME).writeBytes(v1Bytes.copyOf(v1Bytes.size / 2))
        val downloader = FakeDownloader(v1Bytes)

        val result = ModelStore(dir, downloader, spec(v1Bytes)).mount()

        assertTrue(result is ModelMountResult.Ready)
        (result as ModelMountResult.Ready).downloaded
        assertEquals(1, downloader.calls)
        assertArrayEquals(v1Bytes, result.file.readBytes())
    }

    @Test
    fun `changed pinned sha replaces the old model and removes stale files`() {
        val dir = modelsDir()
        ModelStore(dir, FakeDownloader(v1Bytes), spec(v1Bytes)).mount()
        assertTrue(File(dir, ModelArtifacts.FILE_NAME).isFile)

        val v2Spec = spec(v2Bytes, fileName = "chronos3-mini-c512-h64-int8-v2.onnx")
        val downloader = FakeDownloader(v2Bytes)
        val result = ModelStore(dir, downloader, v2Spec).mount()

        assertTrue(result is ModelMountResult.Ready)
        result as ModelMountResult.Ready
        assertTrue(result.downloaded)
        assertEquals(v2Bytes.size.toLong(), result.downloadedBytes)
        assertEquals(1, downloader.calls)
        assertEquals(listOf(v2Spec.fileName), listNames())
        assertArrayEquals(v2Bytes, result.file.readBytes())
    }

    @Test
    fun `new download with a different payload under the same file name replaces the old file`() {
        val dir = modelsDir()
        ModelStore(dir, FakeDownloader(v1Bytes), spec(v1Bytes)).mount()

        val downloader = FakeDownloader(v2Bytes)
        val result = ModelStore(dir, downloader, spec(v2Bytes)).mount()

        assertTrue(result is ModelMountResult.Ready)
        assertTrue((result as ModelMountResult.Ready).downloaded)
        assertEquals(listOf(ModelArtifacts.FILE_NAME), listNames())
        assertArrayEquals(v2Bytes, result.file.readBytes())
    }

    @Test
    fun `download with the wrong size is rejected and leaves no file`() {
        val downloader = FakeDownloader(v1Bytes)
        val result = ModelStore(modelsDir(), downloader, spec(v1Bytes, size = v1Bytes.size + 5L)).mount()

        assertEquals(ModelMountFailure.SIZE_MISMATCH, (result as ModelMountResult.Failed).failure)
        assertTrue(listNames().isEmpty())
    }

    @Test
    fun `download with the wrong sha256 is rejected and no target is created`() {
        val downloader = FakeDownloader(v1Bytes)
        val wrongSha = "0".repeat(64)
        val result = ModelStore(modelsDir(), downloader, spec(v1Bytes, sha = wrongSha)).mount()

        assertEquals(ModelMountFailure.SHA256_MISMATCH, (result as ModelMountResult.Failed).failure)
        assertTrue(listNames().isEmpty())
    }

    @Test
    fun `download error is reported and leaves no partial file`() {
        val downloader = FakeDownloader(v1Bytes, failWith = IOException("offline"))
        val result = ModelStore(modelsDir(), downloader, spec(v1Bytes)).mount()

        assertEquals(ModelMountFailure.DOWNLOAD_FAILED, (result as ModelMountResult.Failed).failure)
        assertEquals("offline", result.detail)
        assertTrue(listNames().isEmpty())
    }

    @Test
    fun `leftover part files are removed on mount`() {
        val dir = modelsDir()
        dir.mkdirs()
        File(dir, "chronos3-mini-c512-h64-int8.onnx.part").writeBytes(ByteArray(10))

        val downloader = FakeDownloader(v1Bytes)
        val result = ModelStore(dir, downloader, spec(v1Bytes)).mount()

        assertTrue(result is ModelMountResult.Ready)
        assertEquals(listOf(ModelArtifacts.FILE_NAME), listNames())
    }

    @Test
    fun `store works when the models directory does not exist yet`() {
        val dir = File(tempDir.toFile(), "deep/files/models/chronos")
        assertFalse(dir.exists())

        val result = ModelStore(dir, FakeDownloader(v1Bytes), spec(v1Bytes)).mount()

        assertTrue(result is ModelMountResult.Ready)
        assertTrue(dir.isDirectory)
    }

    @Test
    fun `pinned spec matches ModelArtifacts constants`() {
        val pinned = ModelSpec.pinned()
        assertEquals(ModelArtifacts.FILE_NAME, pinned.fileName)
        assertEquals(ModelArtifacts.EXPLICIT_DOWNLOAD_URL, pinned.downloadUrl)
        assertEquals(ModelArtifacts.SIZE_BYTES, pinned.sizeBytes)
        assertEquals(ModelArtifacts.SHA256, pinned.sha256)
        assertTrue(pinned.fileName.endsWith(".onnx"))
    }
}
