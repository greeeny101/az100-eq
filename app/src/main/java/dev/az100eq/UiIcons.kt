package dev.az100eq

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's own line icons for navigation, buttons and the earbud / case pictures: 24 × 24, drawn as 1.8-wide
 * round strokes like [SoundIcon], tinted when shown. Our own drawings, not taken from any other app.
 */
enum class UiIcon(private val path: String) {
    HOME("M3.5,11l8.5,-7l8.5,7M6,9v10.5h4.5v-5.5h3v5.5h4.5v-10.5"),
    /** Three slider knobs (the Equaliser page). */
    EQ("M6,4v4M6,12v8M4,10a2,2 0 1,0 4,0a2,2 0 1,0 -4,0M12,4v9M12,17v3M10,15a2,2 0 1,0 4,0a2,2 0 1,0 -4,0" +
        "M18,4v2M18,10v10M16,8a2,2 0 1,0 4,0a2,2 0 1,0 -4,0"),
    SETTINGS("M18.18,9.67L21.02,10.17L21.02,13.83L18.18,14.33L18.01,14.72L19.67,17.08L17.08,19.67L14.72,18.01L14.33,18.18" +
        "L13.83,21.02L10.17,21.02L9.67,18.18L9.28,18.01L6.92,19.67L4.33,17.08L5.99,14.72L5.82,14.33L2.98,13.83L2.98,10.17" +
        "L5.82,9.67L5.99,9.28L4.33,6.92L6.92,4.33L9.28,5.99L9.67,5.82L10.17,2.98L13.83,2.98L14.33,5.82L14.72,5.99" +
        "L17.08,4.33L19.67,6.92L18.01,9.28zM9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0"),
    PLUS("M12,5v14M5,12h14"),
    MINUS("M5,12h14"),
    CHEVRON_DOWN("M6,9l6,6l6,-6"),
    PENCIL("M4,20h4l10.5,-10.5l-4,-4l-10.5,10.5zM13,7l4,4"),
    MORE("M12,5.5v0.1M12,12v0.1M12,18.5v0.1"),
    UNDO("M9,6l-4,4l4,4M5,10h9a5,5 0,0 1 0,10h-3"),
    TRASH("M4,7h16M9,7v-2.5h6v2.5M6,7l1,13h10l1,-13M10,11v5M14,11v5"),
    /** Close: a plain cross. */
    CLOSE("M6.5,6.5l11,11M17.5,6.5l-11,11"),
    /** Save: a floppy disk with its shutter and label. */
    SAVE("M5,4h11l4,4v11a1,1 0,0 1 -1,1h-14a1,1 0,0 1 -1,-1v-14a1,1 0,0 1 1,-1zM8,4v4.5h7v-4.5M7.5,20v-6h9v6"),
    HEADPHONES("M4.5,15v-3a7.5,7.5 0,0 1 15,0v3M4.5,14h2.5v6h-1.5a1,1 0,0 1 -1,-1zM19.5,14h-2.5v6h1.5a1,1 0,0 0 1,-1z"),
    /**
     * A left earbud, stemless like the AZ100: rounded body with its touch pad, and the dome ear tip on a short nozzle
     * pointing up and right (towards the case in the battery row). Mirrored for the right one.
     */
    BUD("M3.5,13c0,-4.6 3.3,-8 7.4,-8c3.9,0 6.6,2.8 6.6,6.6c0,4.4 -3.4,8.2 -7.6,8.2c-3.8,0 -6.4,-2.6 -6.4,-6.8z" +
        "M15.6,7.6l1.1,-1.1M14.9,4.1l5,5c1.6,-1.6 1.8,-3.9 0.5,-5.4c-1.5,-1.5 -3.9,-1.3 -5.5,0.4zM7.6,12.8a2.6,2.6 0 1,0 5.2,0a2.6,2.6 0 1,0 -5.2,0"),
    /** The charging case: a rounded box with its lid seam and light. */
    CASE("M2.5,10a4.5,4.5 0 0,1 4.5,-4.5h10a4.5,4.5 0 0,1 4.5,4.5v5a4.5,4.5 0 0,1 -4.5,4.5h-10a4.5,4.5 0 0,1 -4.5,-4.5z" +
        "M2.5,11.5h19M11,15.8h2");

    val vector: ImageVector by lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(path), fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }
}
