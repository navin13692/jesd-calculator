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

/** Raw text of the six input fields, exactly as typed. [nPrime] is N' (total bits per sample). */
data class JesdInputs(
    val l: String = "2",
    val m: String = "8",
    val f: String = "8",
    val s: String = "1",
    val nPrime: String = "16",
    val fs: String = "650",
) {
    companion object { val DEFAULT = JesdInputs() }
}

/** Why a configuration cannot produce results. */
enum class JesdErrorKind {
    /** One or more inputs are missing, non-numeric, non-positive or not whole numbers. */
    INVALID_INPUT,
    /** F (octets per frame) is above the universal JESD204 limit of 256. */
    F_EXCEEDS_LIMIT,
    /** 8 × L × F ≠ M × S × N', so the samples do not fill the frame exactly. */
    FRAMING_MISMATCH,
    /** Inputs are so large that the rates overflow. */
    TOO_LARGE,
}

sealed class JesdResult {
    /**
     * Hard error: no lane rate, payload or aggregate lane rate is produced.
     * [title] is a short bold headline; [messages] are the diagnostic details.
     */
    data class Error(
        val messages: List<String>,
        val kind: JesdErrorKind = JesdErrorKind.INVALID_INPUT,
        val title: String = "Invalid Configuration",
    ) : JesdResult()
    data class Ok(
        val mode: JesdMode,
        /** The validated N' input (bits per sample). */
        val nPrime: Double,
        val payloadPerLane: Double,
        val laneRate: Double,
        val aggregateLaneRate: Double,
        val warnings: List<String>,
    ) : JesdResult()
}

object JesdCalculator {
    /** Universal JESD204 limit on F (octets per frame). */
    const val MAX_F = 256

    /** Choices offered by the N' dropdown in the UI. Imported configs may hold other values. */
    val N_PRIME_OPTIONS = listOf("8", "12", "16", "24", "32")
    private val MAX_F_BIG = BigInteger.valueOf(MAX_F.toLong())

    private data class Field(val name: String, val raw: String, val integer: Boolean)

    fun calculate(inputs: JesdInputs, mode: JesdMode): JesdResult {
        val fields = listOf(
            Field("L", inputs.l, true),
            Field("M", inputs.m, true),
            Field("F", inputs.f, true),
            Field("S", inputs.s, true),
            Field("N'", inputs.nPrime, true),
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

        val l = values["L"]!!; val f = values["F"]!!
        val s = values["S"]!!; val fs = values["Fs"]!!

        // Exact integer arithmetic on L, M, F, S, N' (all validated whole numbers), so the
        // framing check 8 × L × F == M × S × N' is never fooled by floating-point rounding.
        val lI = exactWhole(inputs.l); val mI = exactWhole(inputs.m); val fI = exactWhole(inputs.f)
        val sI = exactWhole(inputs.s); val npI = exactWhole(inputs.nPrime)

        if (fI > MAX_F_BIG) {
            return JesdResult.Error(
                listOf(
                    "F = ${fmtInt(fI)} is above the limit.",
                    "JESD204 limits F (octets per frame) to 1–256.",
                    "Reduce F to 256 or less.",
                ),
                JesdErrorKind.F_EXCEEDS_LIMIT,
                "Invalid Configuration — F exceeds 256",
            )
        }

        val lhs = BigInteger.valueOf(8).multiply(lI).multiply(fI)   // 8 × L × F
        val samples = mI.multiply(sI)                                // M × S
        val rhs = samples.multiply(npI)                              // M × S × N'
        if (lhs != rhs) {
            val msgs = mutableListOf(
                "8 × L × F = ${fmtInt(lhs)}, but M × S × N' = ${fmtInt(rhs)}.",
                "A valid JESD204 configuration must satisfy 8 × L × F = M × S × N'.",
            )
            val qr = lhs.divideAndRemainder(samples)
            if (qr[1].signum() == 0) {
                msgs += "For these L, M, F, S values, N' must be ${fmtInt(qr[0])}."
            } else {
                msgs += "8 × L × F = ${fmtInt(lhs)} is not divisible by M × S = ${fmtInt(samples)}, " +
                    "so no whole-number N' can satisfy it. Adjust L, M, F or S."
            }
            return JesdResult.Error(msgs, JesdErrorKind.FRAMING_MISMATCH,
                "Invalid Configuration — Framing Mismatch")
        }
        val nPrime = npI.toDouble()

        val payload = (8.0 * f * fs) / (s * 1000.0)
        val lane = payload * mode.encodingFactor
        val aggregate = l * lane

        // No non-fatal warnings are currently defined.
        val warnings = emptyList<String>()
        if (!payload.isFinite() || !lane.isFinite() || !aggregate.isFinite())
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
        n(draft.s) != n(applied.s) || n(draft.nPrime) != n(applied.nPrime) || n(draft.fs) != n(applied.fs)
}
