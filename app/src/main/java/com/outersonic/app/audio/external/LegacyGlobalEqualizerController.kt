package com.outersonic.app.audio.external

import android.media.audiofx.Equalizer
import androidx.media3.common.util.UnstableApi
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
    val message: String = "Global output EQ has not been started.",
    val nativeBandCentersHz: List<Int> = emptyList(),
    val nativeMinimumLevelMillibels: Int? = null,
    val nativeMaximumLevelMillibels: Int? = null,
    val expectedBandLevelsMillibels: List<Short> = emptyList(),
    val readBackBandLevelsMillibels: List<Short?> = emptyList(),
    val matchingBandCount: Int = 0,
    val readableBandCount: Int = 0,
    val isOriginalNativeState: Boolean = true
)

data class MappedGlobalEqualizerCurve(
    val levelsMillibels: List<Short>,
    val positiveGainOffsetDb: Float
)

internal fun countMatchingEqualizerBands(
    expected: List<Short>,
    actual: List<Short?>
): Int = expected.indices.count { index ->
    actual.getOrNull(index) == expected[index]
}

/**
 * Native band readback is diagnostic because some OEM effect stacks do not return
 * every written value consistently. Keep the effect only while Android still
 * reports that this process owns control and that the effect remains enabled.
 */
internal fun globalEqualizerApplyState(
    controlOwned: Boolean,
    enabled: Boolean
): LegacyGlobalEqualizerState = when {
    !controlOwned -> LegacyGlobalEqualizerState.CONTROL_LOST
    enabled -> LegacyGlobalEqualizerState.CONTROL_ACQUIRED
    else -> LegacyGlobalEqualizerState.ERROR
}

/**
 * Android can emit a control-granted callback after a bypass request. Control
 * ownership is not the same as an active Outer Sonic effect: do not erase the
 * user's Bypass state when that callback arrives.
 */
internal fun globalEqualizerControlStatusUpdate(
    currentState: LegacyGlobalEqualizerState,
    controlGranted: Boolean
): LegacyGlobalEqualizerState = when {
    !controlGranted -> LegacyGlobalEqualizerState.CONTROL_LOST
    currentState == LegacyGlobalEqualizerState.BYPASSED -> LegacyGlobalEqualizerState.BYPASSED
    else -> LegacyGlobalEqualizerState.CONTROL_ACQUIRED
}

/**
 * Queue a new profile without fabricating native-control recovery. The persisted
 * service bypass intent and the controller's actual state are separate facts.
 */
internal fun queueExternalPresetWhileBypassed(
    current: LegacyGlobalEqualizerSnapshot,
    presetLabel: String
): LegacyGlobalEqualizerSnapshot = current.copy(
    presetLabel = presetLabel,
    message = "$presetLabel selected. The external bypass remains requested until Resume. Native controller state: ${current.state.name}."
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
 * Public-SDK Equalizer controller for a specific player audio session or
 * the deprecated output-mix session 0 fallback. Session 0 remains OEM-dependent.
 * Original native EQ values are restored on bypass/release whenever control is owned.
 */
class LegacyGlobalEqualizerController private constructor(
    private val audioSessionId: Int,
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
    private var lastPreset: EqualizerPreset? = null

    @Volatile
    var snapshot: LegacyGlobalEqualizerSnapshot = LegacyGlobalEqualizerSnapshot(
        state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
        bandCount = centerFrequenciesHz.size,
        message = "Android granted EQ control for audio session $audioSessionId; audible routing is not verified.",
        nativeBandCentersHz = centerFrequenciesHz,
        nativeMinimumLevelMillibels = minimumLevelMillibels,
        nativeMaximumLevelMillibels = maximumLevelMillibels,
        expectedBandLevelsMillibels = originalBandLevels,
        readBackBandLevelsMillibels = originalBandLevels.map { it },
        matchingBandCount = originalBandLevels.size,
        readableBandCount = originalBandLevels.size,
        isOriginalNativeState = true
    )
        private set

    init {
        equalizer.setControlStatusListener { _, controlGranted ->
            synchronized(lock) {
                if (closed) return@synchronized
                val nextState = globalEqualizerControlStatusUpdate(
                    currentState = snapshot.state,
                    controlGranted = controlGranted
                )
                publish(
                    snapshot.copy(
                        state = nextState,
                        message = when (nextState) {
                            LegacyGlobalEqualizerState.BYPASSED ->
                                "Android still grants EQ control for audio session $audioSessionId; Outer Sonic remains bypassed and original native values are preserved."
                            LegacyGlobalEqualizerState.CONTROL_ACQUIRED ->
                                "Android reports EQ control for audio session $audioSessionId. Audible routing is not independently verified."
                            else ->
                                "Android transferred EQ control for audio session $audioSessionId. Outer Sonic will not compete for control."
                        }
                    )
                )
            }
        }
        publish(snapshot)
    }

    @UnstableApi
    fun applyPreset(preset: EqualizerPreset): LegacyGlobalEqualizerSnapshot {
        require(ExternalGlobalEqualizerPresetMapper.isMappable(preset)) {
            "Only implemented Free or OS ULTRA recipes can be mapped to Android's native EQ."
        }
        val mapped = ExternalGlobalEqualizerPresetMapper.mapPreset(
            preset = preset,
            centerFrequenciesHz = centerFrequenciesHz,
            minimumLevelMillibels = minimumLevelMillibels,
            maximumLevelMillibels = maximumLevelMillibels
        )
        return applyMappedCurve(mapped, preset.gainsDb, preset.label, preset)
    }

    fun applyCurve(gainsDb: List<Float>, presetLabel: String): LegacyGlobalEqualizerSnapshot {
        val mapped = GlobalEqualizerBandMapper.map(gainsDb, centerFrequenciesHz, minimumLevelMillibels, maximumLevelMillibels)
        return applyMappedCurve(mapped, gainsDb, presetLabel, null)
    }

    private fun applyMappedCurve(
        mapped: MappedGlobalEqualizerCurve,
        gainsDb: List<Float>,
        presetLabel: String,
        preset: EqualizerPreset?
    ): LegacyGlobalEqualizerSnapshot = synchronized(lock) {
        if (closed) return@synchronized publish(snapshot.copy(state = LegacyGlobalEqualizerState.CLOSED, message = "EQ handle is closed."))
        if (!hasControl()) return@synchronized publish(snapshot.copy(state = LegacyGlobalEqualizerState.CONTROL_LOST, message = "EQ control for audio session $audioSessionId is not owned by Outer Sonic."))
        try {
            equalizer.setEnabled(false)
            mapped.levelsMillibels.forEachIndexed { index, level -> equalizer.setBandLevel(index.toShort(), level) }
            equalizer.setEnabled(true)

            val stillOwnsControl = hasControl()
            val enabled = runCatching { equalizer.enabled }.getOrDefault(false)
            val state = globalEqualizerApplyState(stillOwnsControl, enabled)
            if (state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED) {
                lastGainsDb = gainsDb.toList()
                lastPresetLabel = presetLabel
                lastPreset = preset
            } else if (stillOwnsControl) {
                restoreOriginalIfControlled()
            }

            // Read back after any safe recovery restore, so diagnostics reflect final native state.
            val restoredOriginal = state != LegacyGlobalEqualizerState.CONTROL_ACQUIRED && stillOwnsControl
            val expectedLevels = when {
                state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED -> mapped.levelsMillibels
                restoredOriginal -> originalBandLevels
                else -> mapped.levelsMillibels
            }
            val readBackLevels = readNativeBandLevels()
            val matchingBands = countMatchingEqualizerBands(expectedLevels, readBackLevels)
            val readableBands = readBackLevels.count { it != null }

            publish(snapshot.copy(
                state = state,
                bandCount = centerFrequenciesHz.size,
                presetLabel = presetLabel,
                positiveGainOffsetDb = if (restoredOriginal) 0f else mapped.positiveGainOffsetDb,
                message = when (state) {
                    LegacyGlobalEqualizerState.CONTROL_ACQUIRED -> "Android reports EQ enabled and retains control for audio session $audioSessionId; $matchingBands/${centerFrequenciesHz.size} mapped bands read back exactly ($readableBands/${centerFrequenciesHz.size} readable). External OS ULTRA is a native-band approximation; spatial rendering is Internal Player only. Audible routing is not independently verified."
                    LegacyGlobalEqualizerState.CONTROL_LOST -> "EQ control was lost while applying the preset to audio session $audioSessionId."
                    else -> "Native EQ did not remain enabled for audio session $audioSessionId. Original values were restored when control remained available."
                },
                nativeBandCentersHz = centerFrequenciesHz,
                nativeMinimumLevelMillibels = minimumLevelMillibels,
                nativeMaximumLevelMillibels = maximumLevelMillibels,
                expectedBandLevelsMillibels = expectedLevels,
                readBackBandLevelsMillibels = readBackLevels,
                matchingBandCount = matchingBands,
                readableBandCount = readableBands,
                isOriginalNativeState = restoredOriginal
            ))
        } catch (error: RuntimeException) {
            val restoredOriginal = hasControl()
            if (restoredOriginal) restoreOriginalIfControlled()
            val expectedLevels = if (restoredOriginal) originalBandLevels else snapshot.expectedBandLevelsMillibels
            val readBackLevels = readNativeBandLevels()
            publish(snapshot.copy(
                state = LegacyGlobalEqualizerState.ERROR,
                positiveGainOffsetDb = if (restoredOriginal) 0f else snapshot.positiveGainOffsetDb,
                message = "EQ apply failed for audio session $audioSessionId: ${error.javaClass.simpleName}.",
                nativeBandCentersHz = centerFrequenciesHz,
                nativeMinimumLevelMillibels = minimumLevelMillibels,
                nativeMaximumLevelMillibels = maximumLevelMillibels,
                expectedBandLevelsMillibels = expectedLevels,
                readBackBandLevelsMillibels = readBackLevels,
                matchingBandCount = countMatchingEqualizerBands(expectedLevels, readBackLevels),
                readableBandCount = readBackLevels.count { it != null },
                isOriginalNativeState = restoredOriginal
            ))
        }
    }

    fun bypass(): LegacyGlobalEqualizerSnapshot = synchronized(lock) {
        if (closed) return@synchronized snapshot
        if (!hasControl()) return@synchronized publish(
            snapshot.copy(
                state = LegacyGlobalEqualizerState.CONTROL_LOST,
                message = "Cannot bypass because Android EQ control for session $audioSessionId was lost."
            )
        )
        try {
            restoreOriginalState()
            val readBackLevels = readNativeBandLevels()
            val matchingBands = countMatchingEqualizerBands(originalBandLevels, readBackLevels)
            publish(
                snapshot.copy(
                    state = LegacyGlobalEqualizerState.BYPASSED,
                    positiveGainOffsetDb = 0f,
                    expectedBandLevelsMillibels = originalBandLevels,
                    readBackBandLevelsMillibels = readBackLevels,
                    matchingBandCount = matchingBands,
                    readableBandCount = readBackLevels.count { it != null },
                    isOriginalNativeState = true,
                    message = "Outer Sonic EQ for audio session $audioSessionId is bypassed; original native values were restored. This is not guaranteed to be a flat EQ response."
                )
            )
        } catch (error: RuntimeException) {
            publish(
                snapshot.copy(
                    state = LegacyGlobalEqualizerState.ERROR,
                    message = "EQ bypass failed: ${error.javaClass.simpleName}."
                )
            )
        }
    }

    @UnstableApi
    fun resume(): LegacyGlobalEqualizerSnapshot {
        lastPreset?.let { return applyPreset(it) }
        val gains = lastGainsDb ?: return publish(
            snapshot.copy(
                state = LegacyGlobalEqualizerState.ERROR,
                message = "No external EQ preset is available to resume for session $audioSessionId."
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
                    message = "EQ handle for audio session $audioSessionId released; original values restored when control was available."
                )
            )
        }
    }

    private fun hasControl(): Boolean = runCatching { equalizer.hasControl() }.getOrDefault(false)

    private fun readNativeBandLevels(): List<Short?> =
        centerFrequenciesHz.indices.map { index ->
            runCatching { equalizer.getBandLevel(index.toShort()) }.getOrNull()
        }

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
            audioSessionId: Int = 0,
            onSnapshotChanged: (LegacyGlobalEqualizerSnapshot) -> Unit
        ): LegacyGlobalEqualizerOpenResult {
            require(audioSessionId >= 0) { "Audio session ID must be zero or positive." }
            var effect: Equalizer? = null
            return try {
                val created = Equalizer(0, audioSessionId)
                effect = created
                if (!created.hasControl()) {
                    created.release()
                    effect = null
                    LegacyGlobalEqualizerOpenResult.Unavailable(
                        LegacyGlobalEqualizerSnapshot(
                            state = LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
                            message = "Android exposed EQ session $audioSessionId but did not grant Outer Sonic control."
                        )
                    )
                } else {
                    val bandCount = created.numberOfBands.toInt()
                    val range = created.bandLevelRange
                    require(bandCount > 0 && range.size >= 2) {
                        "Android EQ returned an invalid band configuration for session $audioSessionId."
                    }
                    val centers = (0 until bandCount).map { band ->
                        created.getCenterFreq(band.toShort()) / 1_000
                    }
                    require(centers.all { it > 0 }) {
                        "Android EQ returned invalid center frequencies for session $audioSessionId."
                    }
                    val originalLevels = (0 until bandCount).map { band ->
                        created.getBandLevel(band.toShort())
                    }
                    val controller = LegacyGlobalEqualizerController(
                        audioSessionId = audioSessionId,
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
                        message = "Android EQ session $audioSessionId is unavailable: ${error.javaClass.simpleName}."
                    )
                )
            }
        }
    }
}