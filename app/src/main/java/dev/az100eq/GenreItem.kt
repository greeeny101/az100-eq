package dev.az100eq

import dev.az100eq.core.Genre

/** The headings genres sit under on Home and the Equaliser page. */
enum class GenreGroup(val label: String) {
    MUSIC("Music"), SCREEN("Movies and TV"), SPOKEN("Spoken");

    companion object {
        /** The app's genres all sit under Music, so Home keeps its one grid until you add genres under other headings. */
        @Suppress("UNUSED_PARAMETER") fun of(g: Genre) = MUSIC

        private val SCREEN_WORDS = listOf("movie", "film", "cinema", "tv", "show", "series", "sitcom", "soap", "action",
            "drama", "horror", "thriller", "sci", "comed", "cartoon", "anim", "documentar", "box", "netflix", "game", "gaming")
        private val SPOKEN_WORDS = listOf("podcast", "book", "audiobook", "story", "stories", "talk", "speech", "news",
            "lecture", "radio drama", "spoken")

        /** The heading a genre called [name] most likely belongs under (word starts, as [GenreLook.suggest]). */
        fun suggest(name: String): GenreGroup {
            val words = name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            fun has(starts: List<String>) = words.any { w -> starts.any { w.startsWith(it) } }
            return when { has(SPOKEN_WORDS) -> SPOKEN; has(SCREEN_WORDS) -> SCREEN; else -> MUSIC }
        }
    }
}

/** How a genre's tile looks: a pictogram, or a short word drawn as the icon (at most [GenreLook.MAX_WORD] letters). */
data class GenreLook(val icon: SoundIcon?, val word: String?) {
    init { require((icon == null) != (word == null)) { "a pictogram or a word" } }

    companion object {
        const val MAX_WORD = 7

        fun of(icon: SoundIcon) = GenreLook(icon, null)

        /** [name]'s first word when it fits as an icon word, else null. */
        fun firstWord(name: String): String? = name.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotEmpty() && it.length <= MAX_WORD }

        /** [s] as an icon word: trimmed, single-spaced, at most [MAX_WORD] characters; null when nothing is left. */
        fun cleanWord(s: String): String? = s.trim().replace(Regex("\\s+"), " ").take(MAX_WORD).trim().ifEmpty { null }

        /** Pictograms a genre can use (not the favourites' sliders, the levels or the info button). */
        val PICTURES: List<SoundIcon> = SoundIcon.entries - setOf(SoundIcon.TUNE, SoundIcon.LEVELS, SoundIcon.INFO, SoundIcon.LINE)

        /**
         * Word starts that suggest a pictogram, most specific first ("female acoustic" is a leaf before a voice).
         * A name's words are matched by how they start, so "movies" finds "movie" and "sci-fi" finds "sci".
         */
        private val HINTS: List<Pair<List<String>, SoundIcon>> = listOf(
            listOf("action", "blockbuster", "explosi") to SoundIcon.BLAST,
            listOf("drama", "theat", "musical") to SoundIcon.MASK,
            listOf("horror", "thriller", "scary", "spook") to SoundIcon.GHOST,
            listOf("sci", "space", "fantasy", "alien") to SoundIcon.ROCKET,
            listOf("comed", "funny", "cartoon", "kids", "anim", "family") to SoundIcon.LAUGH,
            listOf("tv", "show", "series", "sitcom", "soap", "news") to SoundIcon.TV,
            listOf("movie", "film", "cinema") to SoundIcon.FILM,
            listOf("book", "audiobook", "story", "stories", "reading") to SoundIcon.BOOK,
            listOf("game", "gaming") to SoundIcon.GAMEPAD,
            listOf("gym", "workout", "run", "sport", "fitness", "training") to SoundIcon.DUMBBELL,
            listOf("travel", "flight", "plane", "commute") to SoundIcon.PLANE,
            listOf("sleep", "night", "chill", "relax", "calm") to SoundIcon.MOON,
            listOf("acoustic", "folk", "unplugged") to SoundIcon.LEAF,
            listOf("rock", "guitar", "indie", "punk") to SoundIcon.GUITAR,
            listOf("metal") to SoundIcon.BOLT,
            listOf("jazz", "piano", "blues", "soul") to SoundIcon.KEYS,
            listOf("classical", "orchestra", "opera", "symphon") to SoundIcon.HARP,
            listOf("dance", "edm", "techno", "house", "trance", "club") to SoundIcon.PULSE,
            listOf("hip", "rap", "vinyl") to SoundIcon.VINYL,
            listOf("retro", "80s", "90s", "70s", "oldies") to SoundIcon.CASSETTE,
            listOf("love", "romance", "ballad") to SoundIcon.HEART,
            listOf("podcast", "talk", "speech", "dialog") to SoundIcon.BUBBLE,
            listOf("radio") to SoundIcon.RADIO,
            listOf("bass") to SoundIcon.SPEAKER,
            listOf("drum", "percussion") to SoundIcon.DRUM,
            listOf("vocal", "voice", "singer", "female", "male", "choir", "karaoke") to SoundIcon.MIC,
            listOf("headphone", "music") to SoundIcon.HEADPHONES,
            listOf("pop", "hits", "live", "concert") to SoundIcon.STAR,
        )

        /**
         * A look for a genre called [name]: the pictogram its words suggest; else its first word as the icon when that
         * fits; else a music note.
         */
        fun suggest(name: String): GenreLook {
            val words = name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            HINTS.firstOrNull { (starts, _) -> words.any { w -> starts.any { w.startsWith(it) } } }?.let { return of(it.second) }
            return firstWord(name)?.let { GenreLook(null, it) } ?: of(SoundIcon.NOTE)
        }
    }
}

/**
 * A genre on Home and the Equaliser page: one of the app's ([builtIn]) or one of your own. [key] is the built-in
 * genre's name ("ROCK") or "my_<n>"; it is what's kept in the settings.
 */
data class GenreItem(
    val key: String, val label: String, val about: String, val group: GenreGroup, val look: GenreLook, val builtIn: Genre?,
) {
    val mine get() = builtIn == null

    /** The preset's name in the earbuds' slot, so a save can be recognised as this genre ("genre_rock", "genre_my_3"). */
    val presetName get() = builtIn?.preset?.name ?: "genre_$key"

    companion object {
        fun of(g: Genre) = GenreItem(g.name, g.label, g.about, GenreGroup.of(g), GenreLook.of(SoundIcon.forGenre(g)), g)

        val BUILT_IN: List<GenreItem> = Genre.entries.map(::of)

        const val MY_PREFIX = "my_"

        /** The key for a new genre of your own, after the ones in [taken]. */
        fun nextKey(taken: Collection<String>): String =
            MY_PREFIX + ((taken.mapNotNull { it.removePrefix(MY_PREFIX).takeIf { _ -> it.startsWith(MY_PREFIX) }?.toIntOrNull() }.maxOrNull() ?: 0) + 1)
    }
}
