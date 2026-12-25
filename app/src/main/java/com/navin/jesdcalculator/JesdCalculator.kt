package com.navin.jesdcalculator

import java.math.BigInteger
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

/** Why a configuration cannot produce results. */
enum class JesdErrorKind {
    /** One or more inputs are missing, non-numeric, non-positive or not whole numbers. */
    INVALID_INPUT,
    /** (8 × L × F) is not divisible by (M × S), so N' would not be a whole number of bits. */
    N_PRIME_NOT_INTEGER,
    /** N' is a whole number but smaller than N, so a sample cannot fit in the frame. */
    N_PRIME_LESS_THAN_N,
    /** Inputs are so large that the rates overflow. */
    TOO_LARGE,
}

sealed class JesdResult {
    /**
     * Hard error: no N', lane rate, payload or aggregate lane rate is produced.
     * [title] is a short bold headline; [messages] are the diagnostic details.
     */
    data class Error(
        val messages: List<String>,
        val kind: JesdErrorKind = JesdErrorKind.INVALID_INPUT,
        val title: String = "Invalid Configuration",
    ) : JesdResult()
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
        if (errors.isNotEmpty()) return JesdResult.Error(errors, JesdErrorKind.INVALID_INPUT, "Invalid Configuration")

        val l = values["L"]!!; val m = values["M"]!!; val f = values["F"]!!
        val s = values["S"]!!; val n = values["N"]!!; val fs = values["Fs"]!!

        // Exact integer arithmetic on L, M, F, S, N (all validated whole numbers), so the
        // divisibility test for N' is never fooled by floating-point rounding.
        val lI = exactWhole(inputs.l); val mI = exactWhole(inputs.m); val fI = exactWhole(inputs.f)
        val sI = exactWhole(inputs.s); val nI = exactWhole(inputs.n)
        val totalBits = BigInteger.valueOf(8).multiply(lI).multiply(fI)
        val samples = mI.multiply(sI)
        val qr = totalBits.divideAndRemainder(samples)
        if (qr[1].signum() != 0) {
            val approx = totalBits.toDouble() / samples.toDouble()
            val msgs = mutableListOf(
                "N' = (8 × L × F) / (M × S) is not a whole number.",
                "8 × L × F = ${fmtInt(totalBits)} is not divisible by M × S = ${fmtInt(samples)} " +
                    "(remainder ${fmtInt(qr[1])}), so N' = ${formatNPrime(approx)} cannot be an integer.",
            )
            if (approx < n) msgs += "N' would also be less than N = ${fmtInt(nI)}."
            msgs += "Adjust L, F, M or S so that 8 × L × F is a multiple of M × S."
            return JesdResult.Error(msgs, JesdErrorKind.N_PRIME_NOT_INTEGER,
                "Invalid Configuration — N' is not an integer")
        }
        val nPrimeI = qr[0]
        if (nPrimeI < nI) {
            return JesdResult.Error(
                listOf(
                    "N' = (8 × L × F) / (M × S) = ${fmtInt(totalBits)} / ${fmtInt(samples)} = ${fmtInt(nPrimeI)}, " +
                        "which is less than N = ${fmtInt(nI)}.",
                    "Each sample needs at least N bits in the frame, so this configuration cannot be transmitted.",
                    "Increase F or L, or reduce M, S or N.",
                ),
                JesdErrorKind.N_PRIME_LESS_THAN_N,
                "Invalid Configuration — N' is less than N",
            )
        }
        val nPrime = nPrimeI.toDouble()

        val payload = (8.0 * f * fs) / (s * 1000.0)
        val lane = payload * mode.encodingFactor
        val aggregate = l * lane

        // No non-fatal warnings are currently defined; N' not a multiple of 4 or N' > 32 are not flagged.
        val warnings = emptyList<String>()
        if (!lane.isFinite() || !aggregate.isFinite())
            return JesdResult.Error(listOf("Inputs are too large."), JesdErrorKind.TOO_LARGE, "Invalid Configuration")

        return JesdResult.Ok(mode, nPrime, payload, lane, aggregate, warnings)
    }

    /** Whole-number input (already validated) as an exact integer. */
    private fun exactWhole(raw: String): BigInteger =
        java.math.BigDecimal(raw.trim().replace(',', '.')).toBigInteger()

    private fun fmtInt(v: BigInteger): String = v.toString()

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
