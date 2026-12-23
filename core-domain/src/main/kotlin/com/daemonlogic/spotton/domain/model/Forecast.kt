package com.daemonlogic.spotton.domain.model

import java.math.BigDecimal

/**
 * Chronos-3 forecast for one symbol: quantile paths over the horizon, plus optional native
 * min/max projections. Quantile levels must be ascending and each path must cover every step.
 */
data class Forecast(
    val symbol: String,
    val quantileLevels: List<Double>,
    val quantilePaths: List<List<BigDecimal>>,
    val horizonSteps: Int,
    val stepMs: Long,
    val nativeMin: List<BigDecimal>? = null,
    val nativeMax: List<BigDecimal>? = null,
    val q01: List<BigDecimal>? = null,
    val q99: List<BigDecimal>? = null,
) {
    init {
        require(symbol.isNotBlank()) { "symbol must not be blank" }
        require(horizonSteps > 0) { "horizonSteps must be positive" }
        require(stepMs > 0) { "stepMs must be positive" }
        require(quantileLevels.isNotEmpty()) { "quantileLevels must not be empty" }
        require(quantileLevels.size == quantilePaths.size) { "each quantile level needs one path" }
        require(quantileLevels.zipWithNext().all { (a, b) -> a < b }) { "quantileLevels must be strictly ascending" }
        quantilePaths.forEach { path ->
            require(path.size == horizonSteps) { "each quantile path needs horizonSteps values" }
            require(path.all { it.signum() >= 0 }) { "forecast prices must not be negative" }
        }
        nativeMin?.let { require(it.size == horizonSteps) { "nativeMin needs horizonSteps values" } }
        nativeMax?.let { require(it.size == horizonSteps) { "nativeMax needs horizonSteps values" } }
        q01?.let { require(it.size == horizonSteps) { "q01 needs horizonSteps values" } }
        q99?.let { require(it.size == horizonSteps) { "q99 needs horizonSteps values" } }
    }

    fun quantile(level: Double, step: Int): BigDecimal {
        val index = quantileLevels.indexOf(level)
        require(index >= 0) { "quantile level $level is not present" }
        require(step in 0 until horizonSteps) { "step $step is outside 0..${horizonSteps - 1}" }
        return quantilePaths[index][step]
    }

    fun trough(): BigDecimal = quantilePaths.minOf { path -> path.minOf { it } }

    fun peak(): BigDecimal = quantilePaths.maxOf { path -> path.maxOf { it } }

    fun medianPath(): List<BigDecimal> {
        val nearest = quantileLevels.withIndex().minBy { (_, level) -> kotlin.math.abs(level - 0.5) }.index
        return quantilePaths[nearest]
    }
}
