package com.navin.jesdcalculator

import java.util.UUID

/** A saved configuration together with a snapshot of its computed results. */
data class SavedJesdConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val savedAtEpochMs: Long,
    val mode: JesdMode,
    val inputs: JesdInputs,
    val nPrime: Double,
    val payloadPerLaneGbps: Double,
    val laneRateGbps: Double,
    val aggregateLaneRateGbps: Double,
) {
    companion object {
        /** Suggested label, e.g. "JESD204C · L2 M8 F6 S1 @ 650 MSPS". */
        fun suggestedName(mode: JesdMode, i: JesdInputs): String {
            val prefix = when (mode) {
                JesdMode.JESD204C_64B66B -> "JESD204C"
                JesdMode.JESD204C_8B10B -> "JESD204C 8b/10b"
                JesdMode.JESD204B_8B10B -> "JESD204B"
            }
            fun c(s: String) = s.trim().replace(',', '.')
            return "$prefix · L${c(i.l)} M${c(i.m)} F${c(i.f)} S${c(i.s)} @ ${c(i.fs)} MSPS"
        }

        /** Builds a saved entry from inputs and a successful calculation. */
        fun from(mode: JesdMode, inputs: JesdInputs, r: JesdResult.Ok, name: String? = null,
                 now: Long = System.currentTimeMillis(), id: String = UUID.randomUUID().toString()) =
            SavedJesdConfig(
                id = id,
                name = name ?: suggestedName(mode, inputs),
                savedAtEpochMs = now,
                mode = mode,
                inputs = JesdInputs(inputs.l.trim(), inputs.m.trim(), inputs.f.trim(),
                    inputs.s.trim(), inputs.n.trim(), inputs.fs.trim()),
                nPrime = r.nPrime,
                payloadPerLaneGbps = r.payloadPerLane,
                laneRateGbps = r.laneRate,
                aggregateLaneRateGbps = r.aggregateLaneRate,
            )
    }
}

/** Minimal dependency-free JSON reader/writer (works on Android and in plain JVM tests). */
object MiniJson {
    class JsonException(message: String) : Exception(message)

    fun write(value: Any?): String = StringBuilder().also { writeValue(it, value) }.toString()

    private fun writeValue(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> writeString(sb, v)
            is Boolean -> sb.append(v.toString())
            is Int, is Long -> sb.append(v.toString())
            is Double -> if (v.isFinite()) sb.append(v.toString()) else sb.append("null")
            is Float -> if (v.isFinite()) sb.append(v.toString()) else sb.append("null")
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k.toString()); sb.append(':'); writeValue(sb, value)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (e in v) { if (!first) sb.append(','); first = false; writeValue(sb, e) }
                sb.append(']')
            }
            else -> writeString(sb, v.toString())
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
    }

    /** Parses JSON into Map<String, Any?>, List<Any?>, String, Double, Boolean or null. */
    fun parse(text: String): Any? {
        val p = Parser(text.removePrefix("\uFEFF"))
        p.skipWs()
        val v = p.value(0)
        p.skipWs()
        if (!p.atEnd()) throw JsonException("Unexpected text after JSON at position ${p.pos}")
        return v
    }

    private class Parser(val s: String) {
        var pos = 0
        fun atEnd() = pos >= s.length
        fun skipWs() { while (pos < s.length && s[pos].isWhitespace()) pos++ }
        private fun fail(msg: String): Nothing = throw JsonException("$msg at position $pos")

        fun value(depth: Int): Any? {
            if (depth > 64) fail("JSON is nested too deeply")
            if (atEnd()) fail("Unexpected end of JSON")
            return when (val c = s[pos]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) number() else fail("Unexpected character '$c'")
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, pos)) fail("Invalid literal")
            pos += word.length
            return v
        }

        private fun obj(depth: Int): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (!atEnd() && s[pos] == '}') { pos++; return map }
            while (true) {
                skipWs()
                if (atEnd() || s[pos] != '"') fail("Expected a quoted key")
                val key = string()
                skipWs()
                if (atEnd() || s[pos] != ':') fail("Expected ':'")
                pos++
                skipWs()
                map[key] = value(depth + 1)
                skipWs()
                if (atEnd()) fail("Unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return map }
                    else -> fail("Expected ',' or '}'")
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            pos++ // [
            val list = ArrayList<Any?>()
            skipWs()
            if (!atEnd() && s[pos] == ']') { pos++; return list }
            while (true) {
                skipWs()
                list += value(depth + 1)
                skipWs()
                if (atEnd()) fail("Unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return list }
                    else -> fail("Expected ',' or ']'")
                }
            }
        }

        private fun string(): String {
            pos++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail("Unterminated string")
                val c = s[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (atEnd()) fail("Unterminated escape")
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) fail("Invalid unicode escape")
                                val hex = s.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: fail("Invalid unicode escape")
                                sb.append(code.toChar()); pos += 4
                            }
                            else -> fail("Invalid escape '\\$e'")
                        }
                    }
                    c < ' ' -> fail("Control character in string")
                    else -> sb.append(c)
                }
            }
        }

        private fun number(): Double {
            val start = pos
            if (s[pos] == '-') pos++
            while (!atEnd() && (s[pos].isDigit() || s[pos] in ".eE+-")) pos++
            val t = s.substring(start, pos)
            return t.toDoubleOrNull()?.takeIf { it.isFinite() } ?: fail("Invalid number '$t'")
        }
    }
}

/** Converts saved configs to/from the JSON document used for storage and export. */
object SavedConfigJson {
    const val FORMAT = "jesd-calculator-configs"
    const val VERSION = 1

    fun encode(configs: List<SavedJesdConfig>): String {
        val doc = linkedMapOf<String, Any?>(
            "format" to FORMAT,
            "version" to VERSION,
            "configs" to configs.map { c ->
                linkedMapOf<String, Any?>(
                    "id" to c.id,
                    "name" to c.name,
                    "savedAtEpochMs" to c.savedAtEpochMs,
                    "mode" to c.mode.name,
                    "inputs" to linkedMapOf<String, Any?>(
                        "l" to c.inputs.l, "m" to c.inputs.m, "f" to c.inputs.f,
                        "s" to c.inputs.s, "n" to c.inputs.n, "fs" to c.inputs.fs,
                    ),
                    "results" to linkedMapOf<String, Any?>(
                        "nPrime" to c.nPrime,
                        "payloadPerLaneGbps" to c.payloadPerLaneGbps,
                        "laneRateGbps" to c.laneRateGbps,
                        "aggregateLaneRateGbps" to c.aggregateLaneRateGbps,
                    ),
                )
            },
        )
        return pretty(MiniJson.write(doc))
    }

    sealed class DecodeResult {
        data class Ok(val configs: List<SavedJesdConfig>, val skipped: Int) : DecodeResult()
        data class Error(val message: String) : DecodeResult()
    }

    /** Accepts the exported document {"configs":[...]} or a bare array of configs. */
    fun decode(json: String): DecodeResult {
        if (json.isBlank()) return DecodeResult.Error("The file is empty.")
        val root = try { MiniJson.parse(json) } catch (e: MiniJson.JsonException) {
            return DecodeResult.Error("Not valid JSON: ${e.message}")
        } catch (e: Exception) {
            return DecodeResult.Error("Not valid JSON.")
        }
        val list: List<*> = when (root) {
            is List<*> -> root
            is Map<*, *> -> {
                val fmt = root["format"]
                if (fmt != null && fmt != FORMAT) return DecodeResult.Error("This file is not a JESD Calculator export.")
                root["configs"] as? List<*> ?: return DecodeResult.Error("No \"configs\" list found in the file.")
            }
            else -> return DecodeResult.Error("Unexpected JSON structure.")
        }
        val out = ArrayList<SavedJesdConfig>()
        var skipped = 0
        for (e in list) {
            val c = (e as? Map<*, *>)?.let { parseConfig(it) }
            if (c == null) skipped++ else out += c
        }
        if (out.isEmpty() && skipped > 0) return DecodeResult.Error("No valid saved configs found in the file.")
        return DecodeResult.Ok(out, skipped)
    }

    private fun str(v: Any?): String? = when (v) {
        is String -> v
        is Double -> if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        else -> null
    }
    private fun dbl(v: Any?): Double? = when (v) {
        is Double -> v
        is String -> v.toDoubleOrNull()
        else -> null
    }

    private fun parseConfig(m: Map<*, *>): SavedJesdConfig? {
        val id = str(m["id"])?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val mode = (m["mode"] as? String)?.let { name -> JesdMode.entries.firstOrNull { it.name == name } } ?: return null
        val inp = m["inputs"] as? Map<*, *> ?: return null
        val inputs = JesdInputs(
            str(inp["l"]) ?: return null, str(inp["m"]) ?: return null, str(inp["f"]) ?: return null,
            str(inp["s"]) ?: return null, str(inp["n"]) ?: return null, str(inp["fs"]) ?: return null,
        )
        val savedAt = dbl(m["savedAtEpochMs"])?.toLong() ?: 0L
        val name = (m["name"] as? String)?.takeIf { it.isNotBlank() } ?: SavedJesdConfig.suggestedName(mode, inputs)
        val res = m["results"] as? Map<*, *>
        // Recompute the snapshot if results are missing, so imported entries always show results.
        val calc = JesdCalculator.calculate(inputs, mode) as? JesdResult.Ok
        val nPrime = dbl(res?.get("nPrime")) ?: calc?.nPrime ?: return null
        val payload = dbl(res?.get("payloadPerLaneGbps")) ?: calc?.payloadPerLane ?: return null
        val lane = dbl(res?.get("laneRateGbps")) ?: calc?.laneRate ?: return null
        val agg = dbl(res?.get("aggregateLaneRateGbps")) ?: calc?.aggregateLaneRate ?: return null
        return SavedJesdConfig(id, name, savedAt, mode, inputs, nPrime, payload, lane, agg)
    }

    /** Simple pretty printer for compact JSON produced by MiniJson.write. */
    private fun pretty(json: String): String {
        val sb = StringBuilder()
        var indent = 0
        var inStr = false
        var i = 0
        fun nl() { sb.append('\n'); repeat(indent) { sb.append("  ") } }
        while (i < json.length) {
            val c = json[i]
            if (inStr) {
                sb.append(c)
                if (c == '\\') { sb.append(json[i + 1]); i++ }
                else if (c == '"') inStr = false
            } else when (c) {
                '"' -> { inStr = true; sb.append(c) }
                '{', '[' -> {
                    val close = if (c == '{') '}' else ']'
                    if (i + 1 < json.length && json[i + 1] == close) { sb.append(c).append(close); i++ }
                    else { sb.append(c); indent++; nl() }
                }
                '}', ']' -> { indent--; nl(); sb.append(c) }
                ',' -> { sb.append(c); nl() }
                ':' -> sb.append(": ")
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
