package com.daemonlogic.spotton.ml

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Pinned model identity used by [ModelStore]. Defaults to the constants in [ModelArtifacts]. */
data class ModelSpec(
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String,
) {
    companion object {
        fun pinned(): ModelSpec =
            ModelSpec(
                fileName = ModelArtifacts.FILE_NAME,
                downloadUrl = ModelArtifacts.EXPLICIT_DOWNLOAD_URL,
                sizeBytes = ModelArtifacts.SIZE_BYTES,
                sha256 = ModelArtifacts.SHA256,
            )
    }
}

enum class ModelMountFailure {
    DOWNLOAD_FAILED,
    SIZE_MISMATCH,
    SHA256_MISMATCH,
    IO_ERROR,
}

sealed class ModelMountResult {
    /** [downloadedBytes] is 0 when the existing verified file was reused. */
    data class Ready(
        val file: File,
        val downloaded: Boolean,
        val downloadedBytes: Long,
    ) : ModelMountResult()

    data class Failed(
        val failure: ModelMountFailure,
        val detail: String? = null,
    ) : ModelMountResult()
}

fun interface ModelDownloader {
    fun download(url: String, target: File)
}

/**
 * Update-safe model storage.
 *
 * The ONNX file lives in the app-private persistent models directory (under filesDir, never
 * cacheDir). On every mount the existing file is verified by SHA-256. When the hash matches
 * the pinned [ModelSpec], the file is left untouched and no download happens, so an in-place
 * app update reuses the model with 0 bytes downloaded. A download starts only when the file
 * is missing, corrupt, or the pinned SHA-256 changed (for example v1 to v2).
 */
class ModelStore(
    private val modelsDir: File,
    private val downloader: ModelDownloader = HttpModelDownloader(),
    private val spec: ModelSpec = ModelSpec.pinned(),
) {
    fun mount(): ModelMountResult {
        if (!modelsDir.isDirectory && !modelsDir.mkdirs()) {
            return ModelMountResult.Failed(ModelMountFailure.IO_ERROR, "Cannot create $modelsDir")
        }
        deleteTempFiles()
        val target = File(modelsDir, spec.fileName)
        if (target.isFile) {
            val problem = verify(target)
            if (problem == null) {
                deleteStaleModels(target)
                return ModelMountResult.Ready(target, downloaded = false, downloadedBytes = 0L)
            }
            if (!target.delete()) {
                return ModelMountResult.Failed(ModelMountFailure.IO_ERROR, "Cannot remove $target")
            }
        }
        return downloadFresh(target)
    }

    private fun downloadFresh(target: File): ModelMountResult {
        val part = File(modelsDir, "${spec.fileName}.part")
        part.delete()
        val failure = fetch(part)
        if (failure != null) return failure
        val moveFailure = moveIntoPlace(part, target)
        if (moveFailure != null) return moveFailure
        deleteStaleModels(target)
        return ModelMountResult.Ready(target, downloaded = true, downloadedBytes = target.length())
    }

    @Suppress("SwallowedException")
    private fun fetch(part: File): ModelMountResult.Failed? {
        try {
            downloader.download(spec.downloadUrl, part)
        } catch (e: IOException) {
            part.delete()
            return ModelMountResult.Failed(ModelMountFailure.DOWNLOAD_FAILED, e.message)
        }
        if (!part.isFile || part.length() != spec.sizeBytes) {
            val got = if (part.isFile) part.length() else -1L
            part.delete()
            return ModelMountResult.Failed(ModelMountFailure.SIZE_MISMATCH, "expected ${spec.sizeBytes}, got $got")
        }
        val digest = sha256Hex(part)
        if (digest != spec.sha256.lowercase()) {
            part.delete()
            return ModelMountResult.Failed(ModelMountFailure.SHA256_MISMATCH, "got $digest")
        }
        return null
    }

    @Suppress("SwallowedException")
    private fun moveIntoPlace(part: File, target: File): ModelMountResult.Failed? =
        try {
            try {
                Files.move(
                    part.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            null
        } catch (e: IOException) {
            part.delete()
            ModelMountResult.Failed(ModelMountFailure.IO_ERROR, e.message)
        }

    private fun verify(file: File): ModelMountFailure? =
        when {
            file.length() != spec.sizeBytes -> ModelMountFailure.SIZE_MISMATCH
            sha256Hex(file) != spec.sha256.lowercase() -> ModelMountFailure.SHA256_MISMATCH
            else -> null
        }

    private fun deleteTempFiles() {
        modelsDir
            .listFiles { file -> file.isFile && file.name.endsWith(".part") }
            ?.forEach { it.delete() }
    }

    /** Removes older model files (for example a v1 file after the pinned v2 model is in place). */
    private fun deleteStaleModels(target: File) {
        modelsDir
            .listFiles { file ->
                file.isFile && file.name.endsWith(".onnx") && file.name != target.name
            }?.forEach { it.delete() }
    }

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        private val HEX = "0123456789abcdef".toCharArray()

        /** Full SHA-256 hex digest of [file]. Never a length or timestamp shortcut. */
        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return toHex(digest.digest())
        }

        private fun toHex(bytes: ByteArray): String {
            val out = CharArray(bytes.size * 2)
            bytes.forEachIndexed { index, byte ->
                val value = byte.toInt() and 0xFF
                out[index * 2] = HEX[value ushr 4]
                out[index * 2 + 1] = HEX[value and 0x0F]
            }
            return String(out)
        }
    }
}
