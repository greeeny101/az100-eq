package dev.az100eq

import android.content.Context
import dev.az100eq.core.Preset
import org.json.JSONObject
import java.io.File

data class LibraryEntry(val file: File, val preset: Preset?, val error: String?) {
    val name get() = file.nameWithoutExtension
}

/** What this app last stored in a custom slot (the earbuds' slider data only covers 9 bands). */
data class Favourite(val slot: Int, val name: String, val blobHex: String, val toml: String, val savedAt: Long)

/**
 * Preset library: .toml files in the app's external files folder (Android/data/dev.az100eq/files/presets),
 * so `adb push` and the Mac tool's files work as-is. Seeded once from the bundled copies of the eq folder.
 */
class PresetStore(private val ctx: Context) {
    val dir: File = File(ctx.getExternalFilesDir(null), "presets").apply { mkdirs() }
    private val favFile = File(ctx.filesDir, "favourites.json")

    fun seedIfEmpty() {
        val prefs = ctx.getSharedPreferences("store", Context.MODE_PRIVATE)
        if (prefs.getBoolean("seeded", false)) return
        for (name in ctx.assets.list("presets").orEmpty()) {
            val dst = File(dir, name)
            if (!dst.exists()) ctx.assets.open("presets/$name").use { inp -> dst.outputStream().use { inp.copyTo(it) } }
        }
        prefs.edit().putBoolean("seeded", true).apply()
    }

    fun list(): List<LibraryEntry> = dir.listFiles { f -> f.extension == "toml" }.orEmpty().sortedBy { it.name.lowercase() }.map { f ->
        try {
            LibraryEntry(f, Preset.parse(f.nameWithoutExtension, f.readText()), null)
        } catch (e: Exception) {
            LibraryEntry(f, null, e.message ?: e.toString())
        }
    }

    fun write(name: String, text: String): File = File(dir, "${safeName(name)}.toml").apply { writeText(text) }

    companion object {
        /** The file name (without .toml) a preset name is stored under. */
        fun safeName(name: String) = name.trim().removeSuffix(".toml").replace(Regex("[^A-Za-z0-9_.-]+"), "_").ifEmpty { "preset" }
    }

    fun favourites(): Map<Int, Favourite> {
        if (!favFile.exists()) return emptyMap()
        val j = JSONObject(favFile.readText())
        return j.keys().asSequence().associate { k ->
            val o = j.getJSONObject(k)
            k.toInt() to Favourite(k.toInt(), o.getString("name"), o.getString("blob"), o.optString("toml"), o.getLong("savedAt"))
        }
    }

    fun setFavourite(f: Favourite) {
        val j = if (favFile.exists()) JSONObject(favFile.readText()) else JSONObject()
        j.put(f.slot.toString(), JSONObject().put("name", f.name).put("blob", f.blobHex).put("toml", f.toml).put("savedAt", f.savedAt))
        favFile.writeText(j.toString(1))
    }
}
