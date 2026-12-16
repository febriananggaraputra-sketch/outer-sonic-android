package com.outersonic.app.audio.external

import android.media.audiofx.Equalizer
import com.outersonic.app.audio.EqualizerPreset
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

enum class LegacyGlobalEqualizerState {
    NOT_ATTEMPTED, CONTROL_ACQUIRED, CONTROL_NOT_ACQUIRED, CONTROL_LOST,
    BYPASSED, UNSUPPORTED, ERROR, CLOSED
}

data class LegacyGlobalEqualizerSnapshot(
    val state: LegacyGlobalEqualizerState = LegacyGlobalEqualizerState.NOT_ATTEMPTED,
    val bandCount: Int = 0,
    val presetLabel: String? = null,
    val positiveGainOffsetDb: Float = 0f,
    val message: String = "Global output EQ has not been started."
)

data class MappedGlobalEqualizerCurve(
    val levelsMillibels: List<Short>,
    val positiveGainOffsetDb: Float
)

/**
 * Maps the ten-point Outer Sonic curve to native device EQ bands.
 * Positive peaks are offset downward because the native API has no independent preamp.
 */
object GlobalEqualizerBandMapper {
    val targetFrequenciesHz = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

    fun map(
        gainsDb: List<Float>,
        centerFrequenciesHz: List<Int>,
        minimumLevelMillibels: Int,
        maximumLevelMillibels: Int
    ): MappedGlobalEqualizerCurve {
        require(gainsDb.size == targetFrequenciesHz.size) { "Expected exactly ten EQ gain values." }
        require(centerFrequenciesHz.isNotEmpty() && centerFrequenciesHz.all { it > 0 }) {
            "Native EQ center frequencies must be positive."
        }
        require(minimumLevelMillibels <= maximumLevelMillibels) {
            "Native EQ level range is invalid."
        }
        val safeGains = gainsDb.map { if (it.isFinite()) it.coerceIn(-12f, 12f) else 0f }
        val offset = max(0f, safeGains.maxOrNull() ?: 0f)
        val adjusted = safeGains.map { it - offset }
        val levels = centerFrequenciesHz.map { frequency ->
            val gainDb = interpolateLogFrequency(frequency, adjusted)
            (gainDb * 100f).roundToInt()
                .coerceIn(minimumLevelMillibels, maximumLevelMillibels)
                .toShort()
        }
        return MappedGlobalEqualizerCurve(levels, offset)
    }

    private fun interpolateLogFrequency(frequencyHz: Int, gainsDb: List<Float>): Float {
        if (frequencyHz <= targetFrequenciesHz.first()) return gainsDb.first()
        if (frequencyHz >= targetFrequenciesHz.last()) return gainsDb.last()
        val upperIndex = targetFrequenciesHz.indexOfFirst { it >= frequencyHz }
        val lowerIndex = upperIndex - 1
        val lowerFrequency = targetFrequenciesHz[lowerIndex].toDouble()
        val upperFrequency = targetFrequenciesHz[upperIndex].toDouble()
        val fraction = (
            (ln(frequencyHz.toDouble()) - ln(lowerFrequency)) /
                (ln(upperFrequency) - ln(lowerFrequency))
            ).toFloat()
        return gainsDb[lowerIndex] + (gainsDb[upperIndex] - gainsDb[lowerIndex]) * fraction
    }
}

sealed interface LegacyGlobalEqualizerOpenResult {
    data class Ready(val controller: LegacyGlobalEqualizerController) : LegacyGlobalEqualizerOpenResult
    data class Unavailable(val snapshot: LegacyGlobalEqualizerSnapshot) : LegacyGlobalEqualizerOpenResult
}

/**
 * Experimental public-SDK integration using deprecated output-mix session 0.
 * It is opt-in and device dependent. Original native EQ values are restored
 * on bypass/release whenever Outer Sonic still owns effect control.
 */
class LegacyGlobalEqualizerController private constructor(
    private val equalizer: Equalizer,
    private val originalBandLevels: List<Short>,
    private val originalEnabled: Boolean,
    private val centerFrequenciesHz: List<Int>,
    private val minimumLevelMillibels: Int,
    private val maximumLevelMillibels: Int,
    private val onSnapshotChanged: (LegacyGlobalEqualizerSnapshot) -> Unit
) {
    private val lock = Any()
    @Volatile private var closed = false
    private var lastGainsDb: List<Float>? = null
    private var lastPresetLabel: String? = null

    @Volatile
    var snapshot: LegacyGlobalEqualizerSnapshot = LegacyGlobalEqualizerSnapshot(
        state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
        bandCount = centerFrequenciesHz.size,
        message = "Android global output EQ control acquired; audio path is not verified."
    )
        private set

    init {
        equalizer.setControlStatusListener { _, controlGranted ->
            synchronized(lock) {
                if (closed) return@synchronized
                publish(
                    if (controlGranted) {
                        snapshot.copy(
                            state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                            message = "Android returned global EQ control. Audio path is not verified."
                        )
                    } else {
                        snapshot.copy(
                            state = LegacyGlobalEqualizerState.CONTROL_LOST,
                            message = "Android transferred global EQ control to another effect. Outer Sonic will not compete for control."
                        )
                    }
                )
            }
        }
        publish(snapshot)
    }

    fun applyPreset(preset: EqualizerPreset): LegacyGlobalEqualizerSnapshot {
        require(preset.isSelectable) {
            "Only available Free presets can be used by this external test build."
        }
        return applyCurve(preset.gainsDb, preset.label)
    }

    fun applyCurve(gainsDb: List<Float>, presetLabel: String): LegacyGlobalEqualizerSnapshot =
        synchronized(lock) {
            if (closed) return@synchronized publish(
                snapshot.copy(state = LegacyGlobalEqualizerState.CLOSED, message = "Global EQ handle is closed.")
            )
            if (!hasControl()) return@synchronized publish(
                snapshot.copy(
                    state = LegacyGlobalEqualizerState.CONTROL_LOST,
                    message = "Global EQ control is not owned by Outer Sonic."
                )
            )
            try {
                val mapped = GlobalEqualizerBandMapper.map(
                    gainsDb, centerFrequenciesHz, minimumLevelMillibels, maximumLevelMillibels
                )
                equalizer.setEnabled(false)
                mapped.levelsMillibels.forEachIndexed { index, level ->
                    equalizer.setBandLevel(index.toShort(), level)
                }
                equalizer.setEnabled(true)
                lastGainsDb = gainsDb.toList()
                lastPresetLabel = presetLabel
                val state = if (equalizer.enabled && hasControl()) {
                    LegacyGlobalEqualizerState.CONTROL_ACQUIRED
                } else {
                    LegacyGlobalEqualizerState.ERROR
                }
                publish(
                    LegacyGlobalEqualizerSnapshot(
                        state = state,
                        bandCount = centerFrequenciesHz.size,
                        presetLabel = presetLabel,
                        positiveGainOffsetDb = mapped.positiveGainOffsetDb,
                        message = if (state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED) {
                            "Native global EQ accepted and read back ${centerFrequenciesHz.size} bands; third-party audio path is not verified."
                        } else {
                            "Global EQ did not remain enabled after settings were applied."
                        }
                    )
                )
            } catch (error: RuntimeException) {
                restoreOriginalIfControlled()
                publish(
                    snapshot.copy(
                        state = LegacyGlobalEqualizerState.ERROR,
                        message = "Global EQ apply failed: ${error.javaClass.simpleName}."
                    )
                )
            }
        }

    fun bypass(): LegacyGlobalEqualizerSnapshot = synchronized(lock) {
        if (closed) return@synchronized snapshot
        if (!hasControl()) return@synchronized publish(
            snapshot.copy(
                state = LegacyGlobalEqualizerState.CONTROL_LOST,
                message = "Cannot bypass because Android global EQ control was lost."
            )
        )
        try {
            restoreOriginalState()
            publish(
                snapshot.copy(
                    state = LegacyGlobalEqualizerState.BYPASSED,
                    message = "Outer Sonic global EQ is bypassed; original native EQ settings were restored."
                )
            )
        } catch (error: RuntimeException) {
            publish(
                snapshot.copy(
                    state = LegacyGlobalEqualizerState.ERROR,
                    message = "Global EQ bypass failed: ${error.javaClass.simpleName}."
                )
            )
        }
    }

    fun resume(): LegacyGlobalEqualizerSnapshot {
        val gains = lastGainsDb ?: return publish(
            snapshot.copy(
                state = LegacyGlobalEqualizerState.ERROR,
                message = "No external EQ preset is available to resume. Start Global Output EQ again."
            )
        )
        return applyCurve(gains, lastPresetLabel ?: "Selected preset")
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            restoreOriginalIfControlled()
            runCatching { equalizer.setControlStatusListener(null) }
            runCatching { equalizer.release() }
            closed = true
            publish(
                snapshot.copy(
                    state = LegacyGlobalEqualizerState.CLOSED,
                    message = "Global EQ handle released; original native EQ settings restored when control was available."
                )
            )
        }
    }

    private fun hasControl(): Boolean = runCatching { equalizer.hasControl() }.getOrDefault(false)

    private fun restoreOriginalIfControlled() {
        if (hasControl()) runCatching { restoreOriginalState() }
    }

    private fun restoreOriginalState() {
        equalizer.setEnabled(false)
        originalBandLevels.forEachIndexed { index, level ->
            equalizer.setBandLevel(index.toShort(), level)
        }
        equalizer.setEnabled(originalEnabled)
    }

    private fun publish(next: LegacyGlobalEqualizerSnapshot): LegacyGlobalEqualizerSnapshot {
        snapshot = next
        runCatching { onSnapshotChanged(next) }
        return next
    }

    companion object {
        fun open(
            onSnapshotChanged: (LegacyGlobalEqualizerSnapshot) -> Unit
        ): LegacyGlobalEqualizerOpenResult {
            var effect: Equalizer? = null
            return try {
                val created = Equalizer(0, 0)
                effect = created
                if (!created.hasControl()) {
                    created.release()
                    effect = null
                    LegacyGlobalEqualizerOpenResult.Unavailable(
                        LegacyGlobalEqualizerSnapshot(
                            state = LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
                            message = "Android exposed a global EQ instance but did not grant Outer Sonic control."
                        )
                    )
                } else {
                    val bandCount = created.numberOfBands.toInt()
                    val range = created.bandLevelRange
                    require(bandCount > 0 && range.size >= 2) {
                        "Android global EQ returned an invalid band configuration."
                    }
                    val centers = (0 until bandCount).map { band ->
                        created.getCenterFreq(band.toShort()) / 1_000
                    }
                    require(centers.all { it > 0 }) {
                        "Android global EQ returned an invalid center frequency."
                    }
                    val originalLevels = (0 until bandCount).map { band ->
                        created.getBandLevel(band.toShort())
                    }
                    val controller = LegacyGlobalEqualizerController(
                        equalizer = created,
                        originalBandLevels = originalLevels,
                        originalEnabled = created.enabled,
                        centerFrequenciesHz = centers,
                        minimumLevelMillibels = range[0].toInt(),
                        maximumLevelMillibels = range[1].toInt(),
                        onSnapshotChanged = onSnapshotChanged
                    )
                    effect = null
                    LegacyGlobalEqualizerOpenResult.Ready(controller)
                }
            } catch (error: RuntimeException) {
                runCatching { effect?.release() }
                LegacyGlobalEqualizerOpenResult.Unavailable(
                    LegacyGlobalEqualizerSnapshot(
                        state = if (error is UnsupportedOperationException || error is IllegalArgumentException) {
                            LegacyGlobalEqualizerState.UNSUPPORTED
                        } else {
                            LegacyGlobalEqualizerState.ERROR
                        },
                        message = "Android global output Equalizer is unavailable: ${error.javaClass.simpleName}."
                    )
                )
            }
        }
    }
}
