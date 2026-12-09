package dev.az100eq

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import dev.az100eq.core.Genre

/** Line icons for the sounds on the simple screen (24 × 24, drawn as 1.8-wide round strokes, tinted when shown). */
enum class SoundIcon(val label: String, private val path: String) {
    SUN("Sun", "M8,12a4,4 0 1,0 8,0a4,4 0 1,0 -8,0M12,2.5v2.5M12,19v2.5M2.5,12h2.5M19,12h2.5M5.3,5.3l1.8,1.8M16.9,16.9l1.8,1.8M5.3,18.7l1.8,-1.8M16.9,7.1l1.8,-1.8"),
    FLAME("Flame", "M12,2.5c0.5,3.5 6,5.5 6,11a6,6 0 0,1 -12,0c0,-3 1.5,-5 3,-6c0,2.5 1,4 2.5,4.5c1,-3 -0.5,-6.5 0.5,-9.5z"),
    WAVE("Wave", "M2,12c2.5,-5 5.5,-5 8,0s5.5,5 8,0c1,-2 2.5,-3 4,-3"),
    LINE("Flat line", "M3,12h18M3,8.5v7M21,8.5v7"),
    DRUM("Drum", "M4,8a8,3 0 1,0 16,0a8,3 0 1,0 -16,0M4,8v8a8,3 0 0,0 16,0v-8M8,10.7v8M16,10.7v8"),
    SPEAKER("Speaker", "M3.5,12a8.5,8.5 0 1,0 17,0a8.5,8.5 0 1,0 -17,0M8,12a4,4 0 1,0 8,0a4,4 0 1,0 -8,0M11,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0"),
    MIC("Microphone", "M9,6a3,3 0 0,1 6,0v5a3,3 0 0,1 -6,0zM5.5,11a6.5,6.5 0 0,0 13,0M12,17.5v3.5M8.5,21h7"),
    SPARKLE("Sparkle", "M12,3l1.8,6.2l6.2,1.8l-6.2,1.8l-1.8,6.2l-1.8,-6.2l-6.2,-1.8l6.2,-1.8zM19,3v3M17.5,4.5h3"),
    BOLT("Lightning", "M13.5,2.5l-8,11.5h6l-1.5,7.5l8.5,-12h-6z"),
    NOTE("Music note", "M9,18a3,3 0 1,1 -6,0a3,3 0 1,1 6,0M9,18v-13l11,-2v12.5M20,15.5a3,3 0 1,1 -6,0a3,3 0 1,1 6,0"),
    HEART("Heart", "M12,20c-1.5,-1 -8,-5 -8,-10.5a4.2,4.2 0 0,1 8,-1.8a4.2,4.2 0 0,1 8,1.8c0,5.5 -6.5,9.5 -8,10.5z"),
    LEAF("Leaf", "M5,19c0,-8.5 5.5,-14 15,-14c0,9 -5.5,14.5 -14,14.5M5,19.5l9,-9"),
    MOON("Moon", "M19.5,14.5a8,8 0 1,1 -10,-10a6.5,6.5 0 0,0 10,10z"),
    STAR("Star", "M12,3l2.7,5.6l6.1,0.8l-4.5,4.2l1.1,6.1l-5.4,-3l-5.4,3l1.1,-6.1l-4.5,-4.2l6.1,-0.8z"),
    GUITAR("Guitar", "M3.5,15.5a5,5 0 1,0 10,0a5,5 0 1,0 -10,0M7,15.5a1.5,1.5 0 1,0 3,0a1.5,1.5 0 1,0 -3,0M12,12l7,-7M17.5,3.5l3,3"),
    BUBBLE("Speech", "M4,6.5a2.5,2.5 0 0,1 2.5,-2.5h11a2.5,2.5 0 0,1 2.5,2.5v7a2.5,2.5 0 0,1 -2.5,2.5h-7l-4.5,3.5v-3.5a2.5,2.5 0 0,1 -2,-2.5zM8,8.5h8M8,11.5h5"),
    CYMBAL("Cymbal", "M3,9c0,-1.4 4,-2.5 9,-2.5s9,1.1 9,2.5s-4,2.5 -9,2.5s-9,-1.1 -9,-2.5zM12,4.5v2M12,11.5v9M8.5,20.5h7"),
    AIR("Air", "M3,8h11a2.5,2.5 0 1,0 -2.5,-2.5M3,12h15a2.5,2.5 0 1,1 -2.5,2.5M3,16h7"),
    KEYS("Piano", "M3,6.5h18v11h-18zM7.5,11.5v6M12,11.5v6M16.5,11.5v6M6,6.5v5h3v-5M10.5,6.5v5h3v-5M15,6.5v5h3v-5"),
    HARP("Harp", "M6,21v-17c7,0 12,7 12,17zM9.5,8v13M13,11v10M16,15.5v5.5"),
    PULSE("Pulse", "M2,12h4l2.5,-7l4,14l3,-9l2,2h4.5"),
    VINYL("Record", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0M10,12a2,2 0 1,0 4,0a2,2 0 1,0 -4,0M6.5,12a5.5,5.5 0 0,1 5.5,-5.5"),
    CASSETTE("Cassette", "M3,6h18v12h-18zM7,11a1.6,1.6 0 1,0 3.2,0a1.6,1.6 0 1,0 -3.2,0M13.8,11a1.6,1.6 0 1,0 3.2,0a1.6,1.6 0 1,0 -3.2,0M10.2,11h3.6M6.5,18l1.5,-3h8l1.5,3"),
    RADIO("Radio", "M3.5,9.5h17v10h-17zM6,14.5a2.8,2.8 0 1,0 5.6,0a2.8,2.8 0 1,0 -5.6,0M14.5,13h3.5M14.5,16h3.5M6,9.5l11,-5"),
    // pictograms for genres of your own (movies and TV, spoken word, activities)
    BLAST("Explosion", "M12,2.5l1.8,5l4.7,-2.3l-1.6,5l4.6,1.8l-4.6,1.8l1.6,5l-4.7,-2.3l-1.8,5l-1.8,-5l-4.7,2.3l1.6,-5l-4.6,-1.8l4.6,-1.8l-1.6,-5l4.7,2.3z"),
    MASK("Theatre mask", "M5,4.5c4,1.2 10,1.2 14,0v7a7,7 0 0,1 -14,0zM8.3,9.5h2.2M13.5,9.5h2.2M9,14c1.8,1.5 4.2,1.5 6,0"),
    GHOST("Ghost", "M5.5,20.5v-9.5a6.5,6.5 0 0,1 13,0v9.5l-2.2,-1.6l-2.1,1.6l-2.2,-1.6l-2.2,1.6l-2.1,-1.6zM9.5,10.5v1M14.5,10.5v1"),
    ROCKET("Rocket", "M12,2.5c3.5,2.5 5,6.5 4,11.5h-8c-1,-5 0.5,-9 4,-11.5zM8,14l-3,3.5v2l3.5,-1.5M16,14l3,3.5v2l-3.5,-1.5M10.5,17.5l1.5,3.5l1.5,-3.5M10.5,9a1.5,1.5 0 1,0 3,0a1.5,1.5 0 1,0 -3,0"),
    LAUGH("Smile", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0M8,13.5h8c-1,3 -7,3 -8,0zM9,9v0.5M15,9v0.5"),
    TV("TV", "M3,7.5h18v11.5h-18zM8,3.5l4,4l4,-4M8.5,21.5h7"),
    FILM("Clapperboard", "M3.5,10h17v10h-17zM3.3,9.8l-0.6,-3.6l16.3,-2.7l0.6,3.6zM7.3,5.6l2.4,3.2M12.2,4.8l2.4,3.2"),
    BOOK("Book", "M12,6.5c-2,-1.5 -5,-2 -8.5,-1.5v13c3.5,-0.5 6.5,0 8.5,1.5c2,-1.5 5,-2 8.5,-1.5v-13c-3.5,-0.5 -6.5,0 -8.5,1.5zM12,6.5v13"),
    GAMEPAD("Game controller", "M7,8h10a4,4 0 0,1 4,4.5l-0.5,3a2.5,2.5 0 0,1 -4.3,1.3l-1.7,-1.8h-5l-1.7,1.8a2.5,2.5 0 0,1 -4.3,-1.3l-0.5,-3a4,4 0 0,1 4,-4.5zM7.5,10.5v3M6,12h3M15.5,11h0.1M17,13h0.1"),
    DUMBBELL("Dumbbell", "M2.5,12h19M5,8.5v7M7.5,6.5v11M16.5,6.5v11M19,8.5v7"),
    PLANE("Plane", "M12,2.5c0.9,0 1.5,1 1.5,2.5v4l7.5,4.5v2l-7.5,-2v4.5l2,1.5v1.5l-3.5,-1l-3.5,1v-1.5l2,-1.5v-4.5l-7.5,2v-2l7.5,-4.5v-4c0,-1.5 0.6,-2.5 1.5,-2.5z"),
    HEADPHONES("Headphones", "M4,15.5v-3.5a8,8 0 0,1 16,0v3.5M4,14.5h3.5v6h-3.5zM16.5,14.5h3.5v6h-3.5z"),
    TUNE("Sliders", "M4,7h9M17,7h3M13,7a2,2 0 1,0 4,0a2,2 0 1,0 -4,0M4,12h2M10,12h10M6,12a2,2 0 1,0 4,0a2,2 0 1,0 -4,0M4,17h7M15,17h5M11,17a2,2 0 1,0 4,0a2,2 0 1,0 -4,0"),
    LEVELS("Levels", "M4,10v4M8,7v10M12,4v16M16,8v8M20,10.5v3"),
    /** Not a sound: the "what does this do" button. */
    INFO("Info", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0M12,11v5.5M12,7.7v0.1");

    val vector: ImageVector by lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(path), fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }

    companion object {
        /** Custom 1 and 2 both show this one generic EQ icon (sliders); their names tell them apart. */
        val FAVOURITE = TUNE

        /** Custom 1 and 2: [FAVOURITE]. Custom 3 (Genre.SLOT) shows the stored genre's icon, this until there is one. */
        fun defaultFor(slot: Int) = if (slot < Genre.SLOT) FAVOURITE else WAVE

        /** Genres (Genre.SLOT shows the stored genre's icon). */
        fun forGenre(g: Genre) = when (g) {
            Genre.ROCK -> GUITAR; Genre.POP -> STAR; Genre.JAZZ -> KEYS; Genre.CLASSICAL -> HARP
            Genre.HOUSE -> PULSE; Genre.HIP_HOP -> VINYL; Genre.R_AND_B -> MOON; Genre.EIGHTIES -> CASSETTE
            Genre.ACOUSTIC -> LEAF; Genre.BALLADS -> HEART; Genre.RADIO -> RADIO; Genre.PODCAST -> BUBBLE
        }

        /** Technics' built-in modes. */
        fun forMode(mode: Int) = when (mode) {
            0 -> LINE; 1 -> DRUM; 9 -> SPEAKER; 2 -> MIC; 4 -> SPARKLE; 5 -> BOLT; else -> NOTE
        }
    }
}

/** What a band's frequency does, in plain words, with an icon (the preset editor's band rows). */
enum class FreqRegion(private val below: Double, val label: String, val icon: SoundIcon) {
    RUMBLE(45.0, "Deep rumble", SoundIcon.SPEAKER),
    KICK(90.0, "Kick drum", SoundIcon.DRUM),
    BASS(200.0, "Bass", SoundIcon.GUITAR),
    WARMTH(400.0, "Warmth", SoundIcon.FLAME),
    BODY(800.0, "Body", SoundIcon.NOTE),
    VOICES(1600.0, "Voices", SoundIcon.MIC),
    PRESENCE(3500.0, "Presence", SoundIcon.BUBBLE),
    DETAIL(7000.0, "Detail", SoundIcon.SPARKLE),
    CYMBALS(11000.0, "Cymbals", SoundIcon.CYMBAL),
    AIR(Double.MAX_VALUE, "Air", SoundIcon.AIR);

    companion object { fun of(freq: Double) = entries.first { freq < it.below } }
}

/** One line on what each of Technics' built-in modes does, shown under the sound grid. */
val BUILT_IN_ABOUT = mapOf(
    0 to "No EQ: the sound as it is",
    1 to "More bass",
    9 to "Lots more bass",
    2 to "Clearer voices",
    4 to "More treble",
    5 to "Punchy and lively",
)
