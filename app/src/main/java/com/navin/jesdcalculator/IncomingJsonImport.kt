package com.navin.jesdcalculator

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Result of importing a JSON file opened from outside the app. */
sealed class IncomingImportOutcome {
    data class Loaded(
        val config: SavedJesdConfig,
        val importedCount: Int,
        val message: String,
        val allConfigs: List<SavedJesdConfig>,
    ) : IncomingImportOutcome()
    data class Failed(val message: String) : IncomingImportOutcome()
}

/** Pure logic for importing JSON received via ACTION_VIEW / ACTION_SEND. */
object IncomingJsonImport {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val INVALID_MESSAGE = "This file doesn't contain valid JESD Calculator configs."

    /** Extracts the file URI from an incoming VIEW (intent.data) or SEND (EXTRA_STREAM) intent. */
    fun uriFromIntent(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> streamExtra(intent)
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun streamExtra(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri

    /** Reads at most [MAX_BYTES] from the stream; throws if the file is larger. */
    fun readCapped(input: InputStream, maxBytes: Int = MAX_BYTES): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw IllegalArgumentException("File is larger than " + (maxBytes / (1024 * 1024)) + " MB.")
            out.write(buf, 0, n)
        }
        return out.toString("UTF-8")
    }

    fun readUri(context: Context, uri: Uri): String {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Could not open the file.")
        return stream.use { readCapped(it) }
    }

    /**
     * Imports [json] into [store]. On success returns the config to auto-load (the newest imported one).
     * Invalid or unrelated JSON leaves the store untouched.
     */
    fun import(store: JesdConfigStore, json: String): IncomingImportOutcome {
        val r = store.importFromJson(json)
        if (r is JesdConfigStore.ImportResult.Error) return IncomingImportOutcome.Failed(INVALID_MESSAGE)
        r as JesdConfigStore.ImportResult.Ok
        if (r.configs.isEmpty()) return IncomingImportOutcome.Failed(INVALID_MESSAGE)
        val target = r.configs.maxByOrNull { it.savedAtEpochMs } ?: r.configs.last()
        val count = r.configs.size
        val msg = if (count == 1) "Imported & loaded \"" + target.name + "\""
        else "Imported " + count + " config(s) & loaded \"" + target.name + "\""
        return IncomingImportOutcome.Loaded(target, count, msg, sorted(store.loadAll()))
    }
}
