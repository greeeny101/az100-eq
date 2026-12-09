package dev.az100eq

import android.content.Context
import dev.az100eq.core.Genre
import dev.az100eq.core.Preset
import dev.az100eq.core.Rates
import java.io.File

/**
 * Genre sounds kept in the app's private files (genres/<preset name>.toml), so app updates don't overwrite them: your
 * versions of the app's genres (edited, or replaced from a file; one without a file plays the curve built into the
 * app), and the sounds of your own genres.
 */
class GenreStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "genres").apply { mkdirs() }
    private fun file(g: GenreItem) = File(dir, g.presetName + ".toml")

    fun custom(g: GenreItem): Preset? = file(g).takeIf { it.exists() }
        ?.let { f -> runCatching { Preset.parse(g.presetName, f.readText(), maxBands = Genre.MAX_BANDS) }.getOrNull() }

    /** [g]'s sound: its file, else the app's curve (a genre of your own without a readable file plays flat). */
    fun preset(g: GenreItem): Preset = custom(g) ?: g.builtIn?.preset
        ?: Preset(g.presetName, -1.0, emptyList(), Rates.ORDER, "AZ100 EQ genre: ${g.label}")

    /** The app's genres you have your own version of. */
    fun changed(): Set<Genre> = Genre.entries.filter { file(GenreItem.of(it)).exists() }.toSet()

    /** Keep [p] as [g]'s sound: named after the genre, all four rates (it has to play right on every codec). */
    fun set(g: GenreItem, p: Preset) {
        require(p.bands.size <= Genre.MAX_BANDS) { "a genre has at most ${Genre.MAX_BANDS} bands" }
        file(g).writeText(p.copy(name = g.presetName, rates = Rates.ORDER).toToml())
    }

    /** Drop the file: an app genre goes back to the app's curve; one of your own loses its sound (delete it too). */
    fun reset(g: GenreItem) { file(g).delete() }
}
