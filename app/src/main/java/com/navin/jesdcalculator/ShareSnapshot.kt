package com.navin.jesdcalculator

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ShareFormat { JPEG, JSON }

/**
 * Everything needed to share one calculation: mode, inputs, results snapshot and warnings.
 * Pure Kotlin so it can be unit-tested on the JVM.
 */
data class ShareSnapshot(
    val title: String,
    val isSavedConfig: Boolean,
    val mode: JesdMode,
    val inputs: JesdInputs,
    val nPrime: Double,
    val payloadPerLaneGbps: Double,
    val laneRateGbps: Double,
    val aggregateLaneRateGbps: Double,
    val warnings: List<String>,
    val timestampMs: Long,
    /** The config serialized when sharing as JSON (same id/name as the saved entry, if any). */
    val config: SavedJesdConfig,
) {
    /** Parameter label/value pairs drawn on the Share JPEG card, in display order. */
    fun parameterFields(): List<Pair<String, String>> = listOf(
        "L – Lanes" to inputs.l, "M – Converters" to inputs.m,
        "F – Octets/frame/lane" to inputs.f, "S – Samples/frame" to inputs.s,
        "N' – Bits/sample" to inputs.nPrime, "Fs – Sampling (MSPS)" to inputs.fs,
    )

    val subject: String get() = if (isSavedConfig) title else config.name

    companion object {
        /** Snapshot of the currently displayed (computed) calculation. Null if inputs are invalid. */
        fun fromCurrent(inputs: JesdInputs, mode: JesdMode, now: Long = System.currentTimeMillis()): ShareSnapshot? {
            val r = JesdCalculator.calculate(inputs, mode) as? JesdResult.Ok ?: return null
            val clean = JesdInputs(inputs.l.trim(), inputs.m.trim(), inputs.f.trim(),
                inputs.s.trim(), inputs.nPrime.trim(), inputs.fs.trim())
            val cfg = SavedJesdConfig.from(mode, clean, r, now = now)
            return ShareSnapshot(
                title = "JESD Calculator", isSavedConfig = false, mode = mode, inputs = clean,
                nPrime = r.nPrime, payloadPerLaneGbps = r.payloadPerLane, laneRateGbps = r.laneRate,
                aggregateLaneRateGbps = r.aggregateLaneRate, warnings = r.warnings, timestampMs = now, config = cfg,
            )
        }

        /** Snapshot of a saved config, using its stored results; warnings are recomputed from its inputs. */
        fun fromSaved(c: SavedJesdConfig, now: Long = System.currentTimeMillis()): ShareSnapshot {
            val warnings = (JesdCalculator.calculate(c.inputs, c.mode) as? JesdResult.Ok)?.warnings ?: emptyList()
            return ShareSnapshot(
                title = c.name, isSavedConfig = true, mode = c.mode, inputs = c.inputs,
                nPrime = c.nPrime, payloadPerLaneGbps = c.payloadPerLaneGbps, laneRateGbps = c.laneRateGbps,
                aggregateLaneRateGbps = c.aggregateLaneRateGbps, warnings = warnings, timestampMs = now, config = c,
            )
        }

        fun fileTimestamp(ms: Long): String =
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(ms))

        fun jpegFileName(ms: Long) = "jesd-result-" + fileTimestamp(ms) + ".jpg"
        fun jsonFileName(ms: Long) = "jesd-config-" + fileTimestamp(ms) + ".json"

        /** JSON for sharing a single config, in the same format the app's Import JSON reads. */
        fun jsonPayload(snapshot: ShareSnapshot): String = SavedConfigJson.encode(listOf(snapshot.config))

        fun displayTimestamp(ms: Long): String =
            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
    }
}
