package com.navin.jesdcalculator

import android.content.Context
import java.io.File

/**
 * Persists saved configs as JSON in app-private storage (filesDir/saved_jesd_configs.json).
 * Pure java.io, so it can be unit-tested against a temporary directory.
 */
class JesdConfigStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    companion object {
        const val FILE_NAME = "saved_jesd_configs.json"
    }

    sealed class ImportResult {
        /** [added] new entries, [updated] entries replaced because the same id already existed. */
        data class Ok(
            val added: Int, val updated: Int, val skipped: Int, val total: Int,
            /** The configs contained in the imported JSON (de-duplicated by id, last wins). */
            val configs: List<SavedJesdConfig> = emptyList(),
        ) : ImportResult() {
            val imported: Int get() = added + updated
        }
        data class Error(val message: String) : ImportResult()
    }

    @Synchronized
    fun loadAll(): List<SavedJesdConfig> {
        if (!file.exists()) return emptyList()
        val text = try { file.readText(Charsets.UTF_8) } catch (e: Exception) { return emptyList() }
        val r = SavedConfigJson.decode(text)
        return if (r is SavedConfigJson.DecodeResult.Ok) sorted(r.configs) else emptyList()
    }

    /** Adds the config, or replaces the existing one with the same id. Returns newest-first list. */
    @Synchronized
    fun save(config: SavedJesdConfig): List<SavedJesdConfig> {
        val list = loadAll().filter { it.id != config.id } + config
        writeAll(list)
        return sorted(list)
    }

    @Synchronized
    fun delete(id: String): List<SavedJesdConfig> {
        val list = loadAll().filter { it.id != id }
        writeAll(list)
        return sorted(list)
    }

    fun exportToJson(configs: List<SavedJesdConfig>): String = SavedConfigJson.encode(configs)

    /** Merges configs from [json]: same id replaces the stored entry, new ids are appended. */
    @Synchronized
    fun importFromJson(json: String): ImportResult {
        val decoded = when (val d = SavedConfigJson.decode(json)) {
            is SavedConfigJson.DecodeResult.Error -> return ImportResult.Error(d.message)
            is SavedConfigJson.DecodeResult.Ok -> d
        }
        val current = loadAll().toMutableList()
        var added = 0
        var updated = 0
        // De-duplicate within the imported file itself (last occurrence wins).
        val incoming = LinkedHashMap<String, SavedJesdConfig>()
        decoded.configs.forEach { incoming[it.id] = it }
        for (c in incoming.values) {
            val idx = current.indexOfFirst { it.id == c.id }
            if (idx >= 0) { current[idx] = c; updated++ } else { current += c; added++ }
        }
        writeAll(current)
        return ImportResult.Ok(added, updated, decoded.skipped, current.size, incoming.values.toList())
    }

    private fun writeAll(list: List<SavedJesdConfig>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(SavedConfigJson.encode(list), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }
}

fun sorted(list: List<SavedJesdConfig>): List<SavedJesdConfig> = list.sortedByDescending { it.savedAtEpochMs }
