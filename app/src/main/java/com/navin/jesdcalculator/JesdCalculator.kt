package com.navin.jesdcalculator

import java.util.Locale
import kotlin.math.abs

/** Link standard / line encoding. The encoding factor is lineRate / payload bits. */
enum class JesdMode(
    val label: String,
    val badge: String,
    val encodingName: String,
    val factorNum: Int,
    val factorDen: Int,
) {
    JESD204C_64B66B("JESD204C 64b/66b", "JESD204C · 64b/66b", "64b/66b", 66, 64),
    JESD204C_8B10B("JESD204C 8b/10b", "JESD204C · 8b/10b", "8b/10b", 10, 8),
    JESD204B_8B10B("JESD204B 8b/10b", "JESD204B · 8b/10b", "8b/10b", 10, 8);

    val encodingFactor: Double get() = factorNum.toDouble() / factorDen.toDouble()
    val factorText: String get() = "$factorNum / $factorDen"
}

/** Raw text of the six input fields, exactly as typed. */
data class JesdInputs(
    val l: String = "2",
    val m: String = "8",
    val f: String = "6",
    val s: String = "1",
    val n: String = "12",
    val fs: String = "650",
) {
    companion object { val DEFAULT = JesdInputs() }
}

sealed class JesdResult {
    data class Error(val messages: List<String>) : JesdResult()
    data class Ok(
        val mode: JesdMode,
        val nPrime: Double,
        val payloadPerLane: Double,
        val laneRate: Double,
        val aggregateLaneRate: Double,
        val warnings: List<String>,
    ) : JesdResult()
}

object JesdCalculator {
    private data class Field(val name: String, val raw: String, val integer: Boolean)

    fun calculate(inputs: JesdInputs, mode: JesdMode): JesdResult {
        val fields = listOf(
            Field("L", inputs.l, true),
            Field("M", inputs.m, true),
            Field("F", inputs.f, true),
            Field("S", inputs.s, true),
            Field("N", inputs.n, true),
            Field("Fs", inputs.fs, false),
        )
        val errors = mutableListOf<String>()
        val values = mutableMapOf<String, Double>()
        for (fld in fields) {
            val t = fld.raw.trim().replace(',', '.')
            if (t.isEmpty()) { errors += "${fld.name} is required."; continue }
            val v = t.toDoubleOrNull()
            if (v == null || !v.isFinite()) { errors += "${fld.name} must be a number."; continue }
            if (v <= 0.0) { errors += "${fld.name} must be greater than 0."; continue }
            if (fld.integer && v != Math.floor(v)) { errors += "${fld.name} must be a whole number."; continue }
            values[fld.name] = v
        }
        if (errors.isNotEmpty()) return JesdResult.Error(errors)

        val l = values["L"]!!; val m = values["M"]!!; val f = values["F"]!!
        val s = values["S"]!!; val n = values["N"]!!; val fs = values["Fs"]!!

        val nPrime = (8.0 * l * f) / (m * s)
        val payload = (8.0 * f * fs) / (s * 1000.0)
        val lane = payload * mode.encodingFactor
        val aggregate = l * lane

        val warnings = mutableListOf<String>()
        if (!isInteger(nPrime)) warnings += "Note: N' is not an integer"
        if (nPrime < n - 1e-9) warnings += "Note: N' is less than N"
        if (!lane.isFinite() || !aggregate.isFinite()) return JesdResult.Error(listOf("Inputs are too large."))

        return JesdResult.Ok(mode, nPrime, payload, lane, aggregate, warnings)
    }

    fun isInteger(v: Double): Boolean = abs(v - Math.rint(v)) < 1e-9

    /** Integer if whole, otherwise up to [maxDecimals] decimals with trailing zeros trimmed. */
    fun formatNPrime(v: Double, maxDecimals: Int = 4): String {
        if (isInteger(v)) return String.format(Locale.US, "%.0f", v)
        var s = String.format(Locale.US, "%." + maxDecimals + "f", v)
        s = s.trimEnd('0').trimEnd('.')
        return s
    }

    fun formatGbps(v: Double): String = String.format(Locale.US, "%.5f Gbps", v)
}

/** True when the edited inputs/mode differ from the last computed ones (compared trimmed). */
fun hasPendingChanges(draft: JesdInputs, draftMode: JesdMode, applied: JesdInputs, appliedMode: JesdMode): Boolean {
    fun n(s: String) = s.trim()
    return draftMode != appliedMode ||
        n(draft.l) != n(applied.l) || n(draft.m) != n(applied.m) || n(draft.f) != n(applied.f) ||
        n(draft.s) != n(applied.s) || n(draft.n) != n(applied.n) || n(draft.fs) != n(applied.fs)
}
