package com.outersonic.app.audio

/**
 * One user-configurable second-order parametric EQ band.
 * For PEAK, [q] is Q. For shelves, [q] is the RBJ shelf slope (S), limited to 0.3–1.0.
 */
data class ParametricEqBand(
    val enabled: Boolean = false,
    val type: ParametricFilterType = ParametricFilterType.PEAK,
    val frequencyHz: Float = DEFAULT_FREQUENCY_HZ,
    val q: Float = DEFAULT_Q,
    val gainDb: Float = 0f
) {
    fun sanitized(): ParametricEqBand {
        val safeFrequency = if (frequencyHz.isFinite()) {
            frequencyHz.coerceIn(MIN_FREQUENCY_HZ, MAX_FREQUENCY_HZ)
        } else DEFAULT_FREQUENCY_HZ
        val safeQ = if (q.isFinite()) {
            when (type) {
                ParametricFilterType.PEAK -> q.coerceIn(MIN_Q, MAX_PEAK_Q)
                ParametricFilterType.LOW_SHELF,
                ParametricFilterType.HIGH_SHELF -> q.coerceIn(MIN_SHELF_SLOPE, MAX_SHELF_SLOPE)
            }
        } else DEFAULT_Q
        val safeGain = if (gainDb.isFinite()) gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else 0f
        return copy(frequencyHz = safeFrequency, q = safeQ, gainDb = safeGain)
    }

    companion object {
        const val DEFAULT_FREQUENCY_HZ = 1_000f
        const val DEFAULT_Q = 1f
        const val MIN_FREQUENCY_HZ = 20f
        const val MAX_FREQUENCY_HZ = 20_000f
        const val MIN_Q = 0.3f
        const val MAX_PEAK_Q = 10f
        const val MIN_SHELF_SLOPE = 0.3f
        const val MAX_SHELF_SLOPE = 1f
        const val MIN_GAIN_DB = -12f
        const val MAX_GAIN_DB = 12f
    }
}

enum class ParametricFilterType(val label: String) {
    PEAK("Peak"),
    LOW_SHELF("Low Shelf"),
    HIGH_SHELF("High Shelf")
}

object ParametricEqDefaults {
    const val BAND_COUNT = 5
    fun create(): List<ParametricEqBand> = List(BAND_COUNT) { ParametricEqBand() }
}
