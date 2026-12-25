package com.navin.jesdcalculator

/** One contiguous run of bits from a single sample (or its tail bits) inside one octet. */
data class OctetSegment(
    val converterIndex: Int,
    val sampleIndex: Int,
    val msbBit: Int,
    val lsbBit: Int,
    val bitCount: Int,
    val isTail: Boolean,
) {
    /** e.g. "M0 S0 [11:4]" or "M0 S0 T[3:0]". */
    val label: String
        get() = "M$converterIndex S$sampleIndex " + (if (isTail) "T" else "") +
            (if (msbBit == lsbBit) "[$msbBit]" else "[$msbBit:$lsbBit]")

    /** Short chip text used in the table: "M0 S0" / "T". */
    val chipTitle: String get() = if (isTail) "T" else "M$converterIndex S$sampleIndex"

    /** Bit range text: "[11:4]" or "[3]". */
    val rangeText: String get() = if (msbBit == lsbBit) "[$msbBit]" else "[$msbBit:$lsbBit]"
}

/** Description of a single transmitted bit (position 7 = MSB of the octet). */
data class MappedBit(
    val octetBit: Int,
    val converterIndex: Int,
    val sampleIndex: Int,
    val bitIndex: Int,
    val isTail: Boolean,
) {
    val label: String
        get() = "M$converterIndex S$sampleIndex " + (if (isTail) "T" else "") + "[$bitIndex]"
}

data class MappingOctet(val lane: Int, val octet: Int, val segments: List<OctetSegment>, val bits: List<MappedBit>)

data class MappingLane(val lane: Int, val octets: List<MappingOctet>)

sealed class FrameMappingResult {
    data class InvalidMapping(val reason: String) : FrameMappingResult()
    data class ValidMapping(
        val l: Int, val m: Int, val f: Int, val s: Int, val nPrimeBits: Int,
        val nPrime: Int,
        val tailBits: Int,
        val hd: Int,
        val lanes: List<MappingLane>,
    ) : FrameMappingResult()
}

/** JESD204 transport-layer frame mapping (MSB-first packing across L lanes x F octets). */
object JesdFrameMapper {
    const val MAX_L = 64
    const val MAX_F = 256
    private const val MAX_SAMPLES = 4096

    private data class BitRef(val conv: Int, val sample: Int, val bit: Int, val tail: Boolean)

    private fun parseInt(raw: String): Int? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        t.toIntOrNull()?.let { return it }
        val d = t.replace(',', '.').toDoubleOrNull() ?: return null
        return if (d.isFinite() && d == Math.floor(d) && d <= Int.MAX_VALUE) d.toInt() else null
    }

    /** Builds the mapping from the raw input strings (Fs is not needed for mapping). */
    fun map(inputs: JesdInputs): FrameMappingResult {
        val l = parseInt(inputs.l) ?: return FrameMappingResult.InvalidMapping("L must be a whole number.")
        val m = parseInt(inputs.m) ?: return FrameMappingResult.InvalidMapping("M must be a whole number.")
        val f = parseInt(inputs.f) ?: return FrameMappingResult.InvalidMapping("F must be a whole number.")
        val s = parseInt(inputs.s) ?: return FrameMappingResult.InvalidMapping("S must be a whole number.")
        val nPrime = parseInt(inputs.nPrime) ?: return FrameMappingResult.InvalidMapping("N' must be a whole number.")
        return map(l, m, f, s, nPrime)
    }

    /**
     * Maps L lanes x F octets from L, M, F, S and N'. Every bit of the N'-bit sample word is a
     * sample bit (N is no longer a separate input, so there are no tail bits).
     */
    fun map(l: Int, m: Int, f: Int, s: Int, nPrime: Int): FrameMappingResult {
        if (l < 1 || m < 1 || f < 1 || s < 1 || nPrime < 1)
            return FrameMappingResult.InvalidMapping("L, M, F, S and N' must all be at least 1.")
        if (f > JesdCalculator.MAX_F)
            return FrameMappingResult.InvalidMapping(
                "F = $f exceeds 256. JESD204 limits F (octets per frame) to 1–256.")
        if (l > MAX_L || f > MAX_F)
            return FrameMappingResult.InvalidMapping(
                "The mapping table is limited to L ≤ $MAX_L lanes and F ≤ $MAX_F octets per frame (got L=$l, F=$f).")
        val totalBits = 8L * l * f
        val samples = m.toLong() * s.toLong()
        // BigInteger so huge N' values cannot overflow the comparison.
        val needed = java.math.BigInteger.valueOf(samples).multiply(java.math.BigInteger.valueOf(nPrime.toLong()))
        if (!needed.equals(java.math.BigInteger.valueOf(totalBits))) {
            var reason = "8 × L × F = $totalBits, but M × S × N' = $needed, so 8 × L × F ≠ M × S × N'."
            reason += if (totalBits % samples == 0L) " For these L, M, F, S values, N' must be " + (totalBits / samples) + "."
                else " 8 × L × F is not divisible by M × S = $samples, so no whole-number N' can satisfy it."
            return FrameMappingResult.InvalidMapping(reason)
        }
        if (samples > MAX_SAMPLES)
            return FrameMappingResult.InvalidMapping("Too many samples per frame (M × S = $samples) to display.")
        val n = nPrime // every bit of the N'-bit word is a sample bit
        val tail = 0

        // Ordered bit sequence: converters outer, samples inner, data bits MSB-first then tail bits MSB-first.
        val bits = ArrayList<BitRef>(totalBits.toInt())
        for (conv in 0 until m) for (smp in 0 until s) {
            for (b in n - 1 downTo 0) bits += BitRef(conv, smp, b, false)
            for (b in tail - 1 downTo 0) bits += BitRef(conv, smp, b, true)
        }

        val bitsPerLane = 8 * f
        val lanes = ArrayList<MappingLane>(l)
        for (lane in 0 until l) {
            val octets = ArrayList<MappingOctet>(f)
            for (oct in 0 until f) {
                val start = lane * bitsPerLane + oct * 8
                val mapped = ArrayList<MappedBit>(8)
                val segs = ArrayList<OctetSegment>()
                for (k in 0 until 8) {
                    val ref = bits[start + k]
                    mapped += MappedBit(7 - k, ref.conv, ref.sample, ref.bit, ref.tail)
                    val last = segs.lastOrNull()
                    if (last != null && last.converterIndex == ref.conv && last.sampleIndex == ref.sample &&
                        last.isTail == ref.tail && last.lsbBit == ref.bit + 1
                    ) {
                        segs[segs.size - 1] = last.copy(lsbBit = ref.bit, bitCount = last.bitCount + 1)
                    } else {
                        segs += OctetSegment(ref.conv, ref.sample, ref.bit, ref.bit, 1, ref.tail)
                    }
                }
                octets += MappingOctet(lane, oct, segs, mapped)
            }
            lanes += MappingLane(lane, octets)
        }

        // HD = 1 if any sample (data + tail bits) occupies more than one lane.
        var hd = 0
        for (i in bits.indices) {
            val laneOf = i / bitsPerLane
            // find first bit of this sample occurrence: walk back while same converter/sample
            if (i > 0 && bits[i - 1].conv == bits[i].conv && bits[i - 1].sample == bits[i].sample) {
                if (laneOf != (i - 1) / bitsPerLane) { hd = 1; break }
            }
        }

        return FrameMappingResult.ValidMapping(l, m, f, s, nPrime, nPrime, tail, hd, lanes)
    }
}
