package com.daemonlogic.spotton.ml

/**
 * Pinned ONNX model artifact for Spotton. The binary lives in the Spotton GitHub Release
 * (mirrored from the verified AlphaPulse baseline) and is never committed to Git history.
 *
 * Always verify SHA-256 on mount or activation. Never trust length:lastModified shortcuts.
 */
object ModelArtifacts {
    const val REPO_OWNER: String = "Hakim3691"
    const val REPO_NAME: String = "Spotton"
    const val REPO_ID: String = "$REPO_OWNER/$REPO_NAME"
    const val RELEASE_TAG: String = "models-chronos3-mini-onnx-v1"

    const val SOURCE_MODEL: String = "amazon/chronos-3-mini"
    const val SOURCE_URL: String = "https://huggingface.co/amazon/chronos-3-mini"
    const val LICENSE: String = "Apache-2.0"

    const val FILE_NAME: String = "chronos3-mini-c512-h64-int8.onnx"
    const val EXPLICIT_DOWNLOAD_URL: String =
        "https://github.com/$REPO_ID/releases/download/$RELEASE_TAG/$FILE_NAME"

    const val SIZE_BYTES: Long = 50_081_177L
    const val SHA256: String = "6f9f2d01d3b11dea5729c497095fddf32a19dd36cdf6d2cfa1f62a5daa4510df"

    const val MANIFEST_SHA256_FILE: String = "config/model-manifest.json"

    // Baseline v1 capability, verified against the artifact inputs and outputs.
    const val CONTEXT_LENGTH: Int = 512
    const val HORIZON_STEPS: Int = 64
    const val QUANTILE_COUNT: Int = 9
    const val HAS_NATIVE_MIN_MAX: Boolean = false
    const val HAS_COVARIATES: Boolean = false

    /** Relative path under app-private files storage (never cacheDir). */
    const val RELATIVE_PATH: String = "models/chronos/$FILE_NAME"

    /** Stable key for the update check: release tag plus pinned hash. */
    const val ARTIFACT_VERSION_KEY: String = "$RELEASE_TAG:$SHA256"
}
