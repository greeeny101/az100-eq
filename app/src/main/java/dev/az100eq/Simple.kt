package dev.az100eq

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.az100eq.core.Genre
import dev.az100eq.core.NoiseMode
import dev.az100eq.core.Race

/** The friendly names and icons of the three favourites (set on the Equaliser page), and the genre in favourite 3. */
class SimplePrefs(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("simple", Context.MODE_PRIVATE)

    data class Name(val name: String, val about: String)

    /** The name set for Custom [slot], or null when none is set. */
    fun name(slot: Int): Name? = prefs.getString("name$slot", null)?.takeIf { it.isNotBlank() }
        ?.let { Name(it, prefs.getString("about$slot", "") ?: "") }

    fun setName(slot: Int, n: Name?) {
        prefs.edit().putString("name$slot", n?.name?.trim()).putString("about$slot", n?.about?.trim()).apply()
    }

    /**
     * The icon for Custom [slot]: the same generic one for both favourites (an icon picked before 2026-12-07 is
     * ignored); for Genre.SLOT the stored genre's icon.
     */
    fun icon(slot: Int): SoundIcon = if (slot < Genre.SLOT) SoundIcon.FAVOURITE else prefs.getString("icon$slot", null)
        ?.let { runCatching { SoundIcon.valueOf(it) }.getOrNull() } ?: SoundIcon.defaultFor(slot)

    fun setIcon(slot: Int, icon: SoundIcon) { prefs.edit().putString("icon$slot", icon.name).apply() }

    fun icons(): Map<Int, SoundIcon> = (1..3).associateWith { icon(it) }

    /** The editor graph's band dots can be dragged (Settings; off by default: small dots, tap only). */
    var dragDots: Boolean
        get() = prefs.getBoolean("dragDots", false)
        set(v) { prefs.edit().putBoolean("dragDots", v).apply() }

    fun clearIcon(slot: Int) { prefs.edit().remove("icon$slot").apply() }

    /** The key ([GenreItem.key]) of the genre stored in Genre.SLOT, or null when that slot holds something else. */
    var genreKey: String?
        get() = prefs.getString("genre", null)
        set(v) { prefs.edit().putString("genre", v).apply() }

    /** Your own genres, in the order you made them. */
    fun myGenres(): List<GenreItem> = prefs.getString("myGenres", "").orEmpty().split(',').filter { it.isNotEmpty() }.mapNotNull { k ->
        val label = prefs.getString("g.$k.label", null) ?: return@mapNotNull null
        val icon = prefs.getString("g.$k.icon", null)?.let { runCatching { SoundIcon.valueOf(it) }.getOrNull() }
        val word = prefs.getString("g.$k.word", null)?.let(GenreLook::cleanWord)
        val look = if (word != null) GenreLook(null, word) else GenreLook.of(icon ?: SoundIcon.NOTE)
        val group = prefs.getString("g.$k.group", null)?.let { runCatching { GenreGroup.valueOf(it) }.getOrNull() } ?: GenreGroup.MUSIC
        GenreItem(k, label, prefs.getString("g.$k.about", "").orEmpty(), group, look, null)
    }

    /** Add or update [g] (one of your own). */
    fun putMyGenre(g: GenreItem) {
        val keys = prefs.getString("myGenres", "").orEmpty().split(',').filter { it.isNotEmpty() }
        prefs.edit().putString("myGenres", (if (g.key in keys) keys else keys + g.key).joinToString(","))
            .putString("g.${g.key}.label", g.label).putString("g.${g.key}.about", g.about)
            .putString("g.${g.key}.group", g.group.name)
            .putString("g.${g.key}.icon", g.look.icon?.name).putString("g.${g.key}.word", g.look.word)
            .apply()
    }

    fun removeMyGenre(key: String) {
        val keys = prefs.getString("myGenres", "").orEmpty().split(',').filter { it.isNotEmpty() && it != key }
        prefs.edit().putString("myGenres", keys.joinToString(","))
            .remove("g.$key.label").remove("g.$key.about").remove("g.$key.group").remove("g.$key.icon").remove("g.$key.word")
            .apply()
    }

    /** Keys of the genres left off Home's grid (Equaliser page: a genre's menu → Hide on Home). */
    var hiddenGenres: Set<String>
        get() = prefs.getStringSet("hiddenGenres", emptySet()).orEmpty().toSet()
        set(v) { prefs.edit().putStringSet("hiddenGenres", v.toSet()).apply() }

    fun names(): Map<Int, Name> = (1..3).mapNotNull { s -> name(s)?.let { s to it } }.toMap()

    companion object {
        /**
         * A preset's file name as a favourite's name: "_", "-" and runs of spaces become one space (dots stay, for "1.5"), and each word
         * starts with a capital ("bass_boost-v2" → "Bass Boost V2"); the rest of each word is kept ("LDAC", "AutoEQ").
         */
        fun nameFor(presetName: String): String =
            presetName.split(Regex("[\\s_-]+")).filter { it.isNotEmpty() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
                .ifEmpty { presetName.trim() }
    }
}

/** What the simple screen tells the user when it isn't connected. */
enum class SimpleProblem { CONNECTING, NOT_PAIRED, EARBUDS_AWAY, TECHNICS_APP, DISCONNECTED }

/**
 * [connError] from the last connect attempt; [audioConnected] whether the phone has the earbuds' audio (null when
 * unknown). Opening the control channel fails while the Technics app holds it, so with the audio up and a failed
 * connect that is the likely cause.
 */
fun simpleProblem(connecting: Boolean, connError: String?, audioConnected: Boolean?): SimpleProblem = when {
    connecting -> SimpleProblem.CONNECTING
    connError == null -> SimpleProblem.DISCONNECTED
    "No paired device" in connError -> SimpleProblem.NOT_PAIRED
    audioConnected == false -> SimpleProblem.EARBUDS_AWAY
    else -> SimpleProblem.TECHNICS_APP
}

/** Turns the view model's technical messages into words for the Home page's snackbar. */
fun friendlyMessage(m: String) = when {
    "partner earbud" in m -> "Put both earbuds in your ears, then try again."
    "failed" in m -> "That didn't work. Check the earbuds are out of the case, then try again."
    else -> m
}

/** Home: big buttons for the everyday things (the old simple screen): battery, sounds, noise control, genres. */
@Composable
fun HomePage(vm: AppViewModel, openTechnicsInfo: () -> Unit, scroll: ScrollState, modifier: Modifier) {
    LaunchedEffect(Unit) { vm.autoConnect() }
    Column(
        modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (vm.conn != Conn.CONNECTED) {
            ProblemCard(vm, openTechnicsInfo)
        } else {
            vm.battery?.let { BudsRow(it) }
            NoiseSection(vm)
            SoundSection(vm)
            GenreSection(vm)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ProblemCard(vm: AppViewModel, openTechnicsInfo: () -> Unit) {
    val problem = simpleProblem(vm.conn == Conn.CONNECTING || vm.busy == "Connect", vm.connError, vm.earbudsAudioConnected())
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val big = MaterialTheme.typography.titleLarge
            when (problem) {
                SimpleProblem.CONNECTING -> {
                    CircularProgressIndicator()
                    Text("Connecting to your earbuds…", style = big, textAlign = TextAlign.Center)
                }
                SimpleProblem.DISCONNECTED -> {
                    Text("Not connected to your earbuds", style = big, textAlign = TextAlign.Center)
                    Button(onClick = vm::connect, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Connect") }
                }
                SimpleProblem.NOT_PAIRED -> {
                    Text("These earbuds aren't paired with this phone", style = big, textAlign = TextAlign.Center)
                    Text("Pair them in the phone's Bluetooth settings, then come back.", textAlign = TextAlign.Center)
                    Button(onClick = vm::connect, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Try again") }
                }
                SimpleProblem.EARBUDS_AWAY -> {
                    Text("Your earbuds aren't connected to this phone", style = big, textAlign = TextAlign.Center)
                    Text("Take them out of the case and wait a few seconds.", textAlign = TextAlign.Center)
                    Button(onClick = vm::connect, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Try again") }
                }
                SimpleProblem.TECHNICS_APP -> {
                    Text("The Technics app is using your earbuds", style = big, textAlign = TextAlign.Center)
                    Text("Only one app can control them at a time. Tap the button below, then tap Force stop and OK, " +
                        "then come back here.", textAlign = TextAlign.Center)
                    Button(onClick = openTechnicsInfo, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Stop the Technics app") }
                    OutlinedButton(onClick = vm::connect, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Try again") }
                }
            }
        }
    }
}

/**
 * The left earbud, the case and the right earbud, each drawn inside a ring whose arc is its battery level, with its
 * name under it. The ring is green above 50 %, yellow from 21 to 50 % and red at 20 % or less, with a soft glow that
 * breathes like the other lights. The exact level is read out by TalkBack.
 */
@Composable
private fun BudsRow(b: dev.az100eq.bt.Battery) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
            for ((label, icon, mirror, level) in listOf(Quad("Left", UiIcon.BUD, false, b.left),
                Quad("Case", UiIcon.CASE, false, b.case), Quad("Right", UiIcon.BUD, true, b.right))) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {
                    contentDescription = "${if (label == "Case") "Case" else "$label earbud"} ${level?.let { "$it percent" } ?: "unknown"}"
                }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BatteryRing(level, icon, mirror)
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class Quad(val label: String, val icon: UiIcon, val mirror: Boolean, val level: Int?)

/** Battery colours: green above 50 %, yellow from 21 to 50 %, red at 20 % or less. */
private fun batteryColour(level: Int) = when {
    level > 50 -> GLOW_GREEN
    level > 20 -> Color(0xFFF5C518)
    else -> GLOW_RED
}

/**
 * A picture in a ring: the grey track all round, the coloured arc as far as [level] goes, clockwise from the top,
 * with a soft breathing glow along the arc.
 */
@Composable
private fun BatteryRing(level: Int?, icon: UiIcon, mirror: Boolean) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val arc = level?.let { batteryColour(it) }
    val glow by rememberInfiniteTransition(label = "battery")
        .animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
    Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 5.dp.toPx()
            val inset = w / 2 + 3.dp.toPx()  // room inside the box for the glow
            val box = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(w))
            if (level != null && arc != null) {
                val sweep = 360f * level.coerceIn(0, 100) / 100f
                // glow: the same arc, wider and faint, under the real one
                for ((extra, a) in listOf(6.dp to 0.35f, 3.dp to 0.6f)) drawArc(arc.copy(alpha = glow * a), -90f, sweep, false,
                    Offset(inset, inset), box, style = Stroke(w + extra.toPx(), cap = StrokeCap.Round))
                drawArc(arc, -90f, sweep, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Icon(icon.vector, null, Modifier.size(36.dp).graphicsLayer { if (mirror) scaleX = -1f },
            tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

val GLOW_GREEN = Color(0xFF4ADE80)
val GLOW_RED = Color(0xFFEF4444)

/**
 * All the sounds in one card, as icons: Custom 1 and 2 on top, Technics' six below. The one playing glows
 * green and slowly pulses, like the noise control light; its description shows under the grid.
 */
@Composable
private fun SoundSection(vm: AppViewModel) {
    val mode = vm.status?.mode
    val enabled = vm.busy == null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Sound")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Custom 3 (Genre.SLOT) is only ever the genre picked below, so the favourites here are Custom 1 and 2
                Row(Modifier.fillMaxWidth()) {
                    for (slot in 1 until Genre.SLOT) {
                        val m = Race.CUSTOM_MODE.getValue(slot)
                        SoundTile(GenreLook.of(vm.icons.getValue(slot)), vm.names[slot]?.name ?: "Custom $slot", mode == m, enabled) { vm.playSlot(slot) }
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                for (row in Race.BUILT_IN.chunked(3)) {
                    Row(Modifier.fillMaxWidth()) {
                        for (m in row) SoundTile(GenreLook.of(SoundIcon.forMode(m)), Race.MODES.getValue(m), mode == m, enabled) { vm.playMode(m) }
                    }
                }
                val slot = vm.playingSlot()?.takeIf { it != Genre.SLOT }
                val about = slot?.let { vm.names[it]?.about?.takeIf { a -> a.isNotBlank() } } ?: mode?.let { BUILT_IN_ABOUT[it] }
                // always one line tall, empty while a genre plays, so the Genres card below doesn't jump
                Text(about ?: "", Modifier.fillMaxWidth().padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 1)
                if (slot != null && vm.slotUsesHighRate(slot) == true) {
                    Text("This sound plays too loud on the phone's current connection. Pick another one.",
                        Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/**
 * Genres: the earbuds hold three custom sounds and the third ([Genre.SLOT]) is kept for genres, so picking one stores
 * it there (a few seconds) and plays it.
 */
@Composable
private fun GenreSection(vm: AppViewModel) {
    val playingGenreSlot = vm.status?.mode == Race.CUSTOM_MODE.getValue(Genre.SLOT)
    val storing = vm.busy?.takeIf { it.startsWith(AppViewModel.STORE_GENRE) }?.removePrefix(AppViewModel.STORE_GENRE)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Genres")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val shown = vm.genres.filter { it.key !in vm.hiddenGenres }.groupBy { it.group }.toSortedMap()
                if (shown.isEmpty()) Text("All genres are hidden. Show them again from the Equaliser page.",
                    Modifier.fillMaxWidth().padding(8.dp), style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // headings only once there's more than one group to tell apart
                for ((group, items) in shown) {
                    if (shown.size > 1) Text(group.label, Modifier.padding(start = 8.dp, top = 6.dp),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (row in items.chunked(3)) Row(Modifier.fillMaxWidth()) {
                        for (g in row) SoundTile(g.look, g.label, playingGenreSlot && vm.genre?.key == g.key, vm.busy == null) {
                            vm.playGenre(g)
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                // while storing, what's happening; otherwise the playing genre's description (as the Sound card does)
                // always one line tall, so the page doesn't change height when you switch between a sound and a genre
                Text(storing?.let { "Putting $it on your earbuds…" } ?: vm.genre?.takeIf { playingGenreSlot }?.about ?: "",
                    Modifier.fillMaxWidth().padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 1)
                if (playingGenreSlot && vm.genre != null && vm.slotUsesHighRate(Genre.SLOT) == true) {
                    Text("This sound plays too loud on the phone's current connection. Pick another one.",
                        Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** One sound: its icon over its name. Tapping plays it; the playing one glows. */
@Composable
private fun RowScope.SoundTile(look: GenreLook, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
            .selectable(selected = on, enabled = enabled, role = Role.RadioButton) { if (!on) onClick() }
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            if (on) GlowingIcon(look) else GenreGlyph(look, 34.dp, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(label, Modifier.padding(horizontal = 3.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 2,
            fontWeight = if (on) FontWeight.SemiBold else null,
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The playing sound's icon: green, with a soft glow that breathes like the noise control light. */
@Composable
private fun GlowingIcon(look: GenreLook) {
    val t = rememberInfiniteTransition(label = "sound")
    val glow by t.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
    val scale by t.animateFloat(1f, 1.07f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scale")
    Canvas(Modifier.size(50.dp)) {
        drawCircle(Brush.radialGradient(listOf(GLOW_GREEN.copy(alpha = glow), Color.Transparent), center, size.minDimension / 2),
            size.minDimension / 2, center)
    }
    GenreGlyph(look, 34.dp, GLOW_GREEN, Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
}

/**
 * Noise control as one row of chips: Off, Noise cancelling, Ambient; the one on is filled and bold. When noise
 * cancelling or ambient is on, its chip gets a green border with a soft glow that slowly breathes, like the playing
 * sound's icon. (The row wraps only at very large font sizes.)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoiseSection(vm: AppViewModel) {
    val n = vm.noise ?: return
    // the chips stay fully drawn while something else talks to the earbuds (a genre being stored, a sound switch):
    // greying them out made them fade and flicker. A tap then is ignored, as op() runs one command at a time.
    val enabled = true
    val glow = breathingGlow("noise")
    FlowRow(Modifier.fillMaxWidth().semantics { contentDescription = "Noise control" },
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (m in listOf(NoiseMode.OFF, NoiseMode.NOISE_CANCELLING, NoiseMode.AMBIENT)) {
            val on = n.mode == m
            val lit = on && m != NoiseMode.OFF
            FilterChip(
                selected = on, enabled = enabled,
                // soft glow outside the chip's 32 dp visible body
                modifier = if (lit) Modifier.glowOutline(GLOW_GREEN, glow, body = 32.dp, radius = 8.dp) else Modifier,
                border = if (lit) BorderStroke(2.dp, GLOW_GREEN) else FilterChipDefaults.filterChipBorder(enabled = enabled, selected = on),
                onClick = { if (!on && vm.busy == null) vm.setNoise(m, n.ncLevel, n.ambientLevel) },
                label = { Text(m.label, fontWeight = if (on) FontWeight.SemiBold else null, maxLines = 1, softWrap = false) },
            )
        }
    }
}

/** The name and one-line description that Home (and the tile) shows for Custom [slot]. An empty name clears it. */
@Composable
fun NameDialog(vm: AppViewModel, slot: Int, onDone: () -> Unit) {
    val cur = vm.names[slot]
    var name by remember { mutableStateOf(cur?.name ?: "") }
    var about by remember { mutableStateOf(cur?.about ?: "") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Name: Custom $slot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name, e.g. Everyday") }, singleLine = true)
                OutlinedTextField(about, { about = it.take(60) }, label = { Text("Description, e.g. Balanced, for music") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.setName(slot, name.takeIf { it.isNotBlank() }?.let { SimplePrefs.Name(it, about) }); onDone()
            }) { Text("Save") }
        },
        // No Clear button: next to Cancel it was too easy to hit by mistake (it wiped Custom 1's name on 2026-12-06).
        // Emptying the name and pressing Save clears it.
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
