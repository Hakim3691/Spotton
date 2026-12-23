package com.daemonlogic.spotton.ml

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModelArtifactsTest {
    @Test
    fun `download url points at the Spotton release, not AlphaPulse`() {
        assertTrue(ModelArtifacts.EXPLICIT_DOWNLOAD_URL.startsWith("https://github.com/Hakim3691/Spotton/releases/download/"))
        assertTrue(ModelArtifacts.EXPLICIT_DOWNLOAD_URL.endsWith("/${ModelArtifacts.FILE_NAME}"))
        assertTrue(ModelArtifacts.EXPLICIT_DOWNLOAD_URL.contains(ModelArtifacts.RELEASE_TAG))
    }

    @Test
    fun `size and sha256 stay pinned to the verified baseline`() {
        assertEquals(50_081_177L, ModelArtifacts.SIZE_BYTES)
        assertEquals("6f9f2d01d3b11dea5729c497095fddf32a19dd36cdf6d2cfa1f62a5daa4510df", ModelArtifacts.SHA256)
        assertEquals(64, ModelArtifacts.SHA256.length)
        assertTrue(ModelArtifacts.SHA256.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun `v2 re-export tag is reserved for the full capability artifact`() {
        assertTrue(ModelArtifacts.RELEASE_TAG.endsWith("-v1"))
    }

    @Test
    fun `persistent relative path is under files storage, never cache or tmp`() {
        assertEquals("models/chronos/chronos3-mini-c512-h64-int8.onnx", ModelArtifacts.RELATIVE_PATH)
        assertTrue(ModelArtifacts.RELATIVE_PATH.startsWith("models/"))
        assertTrue(!ModelArtifacts.RELATIVE_PATH.contains("cache", ignoreCase = true))
        assertTrue(!ModelArtifacts.RELATIVE_PATH.contains("tmp", ignoreCase = true))
    }
}
