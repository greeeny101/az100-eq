package dev.az100eq

import android.content.Context
import dev.az100eq.core.Genre
import dev.az100eq.core.Preset
import dev.az100eq.core.Rates
import java.io.File

/**
 * The user's own versions of the genres (edited, or replaced from a file), kept as genres/<name>.toml in the app's
 * private files so app updates don't overwrite them. A genre without a file plays the curve built into the app.
 */
class GenreStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "genres").apply { mkdirs() }
    private fun file(g: Genre) = File(dir, g.preset.name + ".toml")

    fun custom(g: Genre): Preset? = file(g).takeIf { it.exists() }
        ?.let { f -> runCatching { Preset.parse(g.preset.name, f.readText(), maxBands = Genre.MAX_BANDS) }.getOrNull() }

    fun preset(g: Genre): Preset = custom(g) ?: g.preset

    fun changed(): Set<Genre> = Genre.entries.filter { file(it).exists() }.toSet()

    /** Keep [p] as [g]'s sound: named after the genre, all four rates (it has to play right on every codec). */
    fun set(g: Genre, p: Preset) {
        require(p.bands.size <= Genre.MAX_BANDS) { "a genre has at most ${Genre.MAX_BANDS} bands" }
        file(g).writeText(p.copy(name = g.preset.name, rates = Rates.ORDER).toToml())
    }

    fun reset(g: Genre) { file(g).delete() }
}
