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
    /** Not a sound: the "what does this do" button. */
    INFO("Info", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0M12,11v5.5M12,7.7v0.1");

    val vector: ImageVector by lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(path), fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }

    companion object {
        /** Icons a favourite can have (Rename in Advanced). */
        val FOR_FAVOURITES = listOf(SUN, FLAME, WAVE, NOTE, HEART, LEAF, MOON, STAR)

        /** Until one is picked: sun for Custom 1 (Bright), flame for 2 (Rich), wave for 3 (Smooth). */
        fun defaultFor(slot: Int) = when (slot) { 1 -> SUN; 2 -> FLAME; else -> WAVE }

        /** Genres (Genre.SLOT shows the stored genre's icon). */
        fun forGenre(g: Genre) = when (g) {
            Genre.ROCK -> GUITAR; Genre.POP -> STAR; Genre.JAZZ -> KEYS; Genre.CLASSICAL -> HARP
            Genre.ELECTRONIC -> PULSE; Genre.HIP_HOP -> VINYL; Genre.ACOUSTIC -> LEAF; Genre.PODCAST -> BUBBLE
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
