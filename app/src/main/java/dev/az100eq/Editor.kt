package dev.az100eq

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.az100eq.core.Band
import dev.az100eq.core.BandType
import dev.az100eq.core.Coef
import dev.az100eq.core.Fit
import dev.az100eq.core.Genre
import dev.az100eq.core.Limits
import dev.az100eq.core.Preset
import dev.az100eq.core.RateSet
import dev.az100eq.core.Rates
import dev.az100eq.core.fmtG
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

/** Editable copy of a preset. [originalName] is the library name it came from (null for a new preset). */
class EditorState(
    val originalName: String?, start: Preset,
    /** Editing this genre's sound (all four rates, at most Genre.MAX_BANDS bands; saved as the genre, not to the library). */
    val genre: GenreItem? = null,
    /** What Reset's "Undo my changes" and the unsaved-changes check compare with (a replacement file starts elsewhere). */
    private val initial: Preset = start,
) {
    var name by mutableStateOf(start.name)
    var master by mutableStateOf(start.masterDb)
    val bands = mutableStateListOf<Band>().apply { addAll(start.bands) }
    var rates by mutableStateOf(start.rates)
    var live by mutableStateOf(false)
    /** The band being edited (index into [bands]); null until one is picked. */
    var selected by mutableStateOf<Int?>(null)
    /** Each band as it was when the editor opened (null for a band added since): "Reset band" goes back to it. */
    private val origin = mutableStateListOf<Band?>().apply { addAll(start.bands) }
    private val comment = start.comment

    fun preset() = Preset(name.trim().ifEmpty { "preset" }, master, bands.toList(), rates, comment)
    val dirty get() = preset() != initial

    /** The sound settings (bands, master, rates) differ from when the editor opened. The name doesn't count. */
    val soundChanged get() = master != initial.masterDb || bands.toList() != initial.bands || rates != initial.rates
    val isFlat get() = master == FLAT_MASTER && bands.all { it.gain == 0.0 }
    val startedFlat = start.masterDb == FLAT_MASTER && start.bands.all { it.gain == 0.0 }

    /** Back to the sound the editor opened with (the name stays as typed). */
    fun undoChanges() {
        master = initial.masterDb; bands.clear(); bands.addAll(initial.bands); rates = initial.rates
        origin.clear(); origin.addAll(initial.bands)
    }

    /** The picked band, or the lowest one when none is picked (or the picked one is gone). */
    val current: Int? get() = selected?.takeIf { it in bands.indices } ?: bands.indices.minByOrNull { bands[it].freq }

    /** Bands in frequency order (indexes into [bands]), for the band chips. */
    val byFreq: List<Int> get() = bands.indices.sortedBy { bands[it].freq }

    /** A new 0 dB peak in the widest gap between the bands; returns its index. */
    fun addBand(): Int {
        bands.add(Band(BandType.PEAK, Steps.newBandFreq(bands.map { it.freq }), 0.0, 1.4))
        origin.add(null)
        return bands.lastIndex
    }

    fun removeBand(i: Int) {
        bands.removeAt(i); origin.removeAt(i)
        selected = null
    }

    /** Swap in a whole new set of bands (refit): none of them has an earlier version to go back to. */
    fun replaceBands(new: List<Band>) {
        bands.clear(); bands.addAll(new)
        origin.clear(); repeat(new.size) { origin.add(null) }
    }

    /**
     * Take the sound from a file: its master and bands, and its rates (a genre keeps all four while it fits). A new
     * preset also takes the file's name. Undo goes back to what the editor opened with, not to the file.
     */
    fun loadFrom(p: Preset) {
        master = p.masterDb.coerceIn(Steps.MASTER_MIN, 0.0)
        replaceBands(p.bands)
        rates = if (genre != null && p.bands.size <= Genre.MAX_BANDS) Rates.ORDER else p.rates
        if (originalName == null && genre == null) name = p.name
        selected = null
    }

    /** What "Reset band" sets band [i] to: as it was when the editor opened, or 0 dB for an added band; null = nothing to do. */
    fun resetTarget(i: Int): Band? {
        val b = bands.getOrNull(i) ?: return null
        val o = origin.getOrNull(i)
        return if (o != null) o.takeIf { it != b } else b.copy(gain = 0.0).takeIf { it != b }
    }

    /** Every band to 0 dB and the master to −1 dB, keeping the bands themselves. */
    fun makeFlat() { for (i in bands.indices) bands[i] = bands[i].copy(gain = 0.0); master = FLAT_MASTER }
    val rateSet get() = RateSet.of(rates)
    val maxBands get() = rateSet?.maxBands ?: minOf(Limits.CLEAN_BANDS, Limits.maxBands(rates.size, save = true))

    companion object {
        const val FLAT_MASTER = -1.0

        /** Edit [g], starting from [start] (its current sound, or a file to replace it with). */
        fun forGenre(g: GenreItem, current: Preset, start: Preset = current): EditorState {
            val fix = { p: Preset -> p.copy(name = g.presetName, rates = if (p.bands.size <= Genre.MAX_BANDS) Rates.ORDER else p.rates) }
            return EditorState(null, fix(start), g, fix(current))
        }

        /** A new preset: the default rate set's fit layout, flat, loudest point at −1 dB. */
        fun blank(name: String): EditorState {
            val set = RateSet.DEFAULT
            val bands = Fit.layoutFor(set.maxBands).map { Band(it.type, it.freq, 0.0, it.q) }
            return EditorState(null, Preset(name, FLAT_MASTER, bands, set.rates, "made in the AZ100 EQ app"))
        }
    }
}

private fun sig(x: Double, digits: Int) = BigDecimal(x).round(MathContext(digits)).toDouble()
private fun r1(x: Double) = Fit.round1(x)
private fun hz(f: Double) = if (f >= 1000) "${fmtG(sig(f / 1000, 3))} kHz" else "${fmtG(sig(f, 3))} Hz"

/** One numeric value the user types in exactly. */
private data class Exact(val label: String, val text: String, val range: ClosedFloatingPointRange<Double>, val apply: (Double) -> Unit)

private data class RefitAsk(val set: RateSet, val forced: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: AppViewModel, st: EditorState, snack: SnackbarHostState) {
    var exact by remember { mutableStateOf<Exact?>(null) }
    var refit by remember { mutableStateOf<RefitAsk?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    var askOverwrite by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var askRates by remember { mutableStateOf(false) }
    val p = st.preset()
    val connected = vm.conn == Conn.CONNECTED
    val ctx = LocalContext.current
    // Import from a file: an AZ100 EQ preset or an AutoEQ / Equalizer APO text replaces the sound being edited.
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val (fileName, text) = try { readPickedFile(ctx, uri) } catch (e: Exception) {
            vm.message = "Couldn't read that file: ${e.message}"; return@rememberLauncherForActivityResult
        }
        val got = vm.readPresetFile(fileName, text) ?: return@rememberLauncherForActivityResult
        st.loadFrom(got)
        vm.log("editor: imported $fileName (${got.bands.size} bands, master ${got.masterDb} dB)")
        // more bands than the rates allow: offer the refit straight away
        val set = if (st.genre != null) RateSet.ALL.takeIf { st.bands.size > Genre.MAX_BANDS } else st.rateSet
        if (set != null && st.bands.size > set.maxBands) refit = RefitAsk(set, forced = true)
        else vm.message = "Imported $fileName (${got.bands.size} bands)"
    }

    fun exit() { if (st.live) vm.endLive(); vm.editing = null }
    fun close() = if (st.dirty) askDiscard = true else exit()
    fun doSave() {
        val saved = vm.saveToLibrary(p)
        vm.message = "Saved $saved to the library. Store it in Custom 1–3 from its row."
        exit()
    }
    fun save() {
        st.genre?.let { g -> vm.saveGenre(g, p); exit(); return }
        val target = PresetStore.safeName(p.name)
        if (target != st.originalName && vm.libraryHas(target)) askOverwrite = target else doSave()
    }
    fun peakFix() { st.master = r1(st.master - 1.0 - analyse(st.preset(), vm.codec).peakDb).coerceIn(Steps.MASTER_MIN, 0.0) }

    BackHandler { close() }
    LaunchedEffect(st) { if (st.genre != null && st.bands.size > Genre.MAX_BANDS) refit = RefitAsk(RateSet.ALL, forced = true) }
    LaunchedEffect(p, st.live, connected) { if (st.live && connected) vm.queueLive(p) }
    val a = remember(p, vm.codec) { analyse(p, vm.codec) }
    val sel = st.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column(if (st.genre == null) Modifier.clickable(onClickLabel = "Rename") { naming = true } else Modifier) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(st.genre?.label ?: st.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (st.genre == null) Icon(UiIcon.PENCIL.vector, null, Modifier.padding(start = 6.dp).size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        // under the title, only when live preview has a problem (red). Working live shows as the
                        // green Live chip; unsaved changes as the red Save chip.
                        val liveProblem = when {
                            !st.live -> null
                            !connected -> "Live: not connected"
                            vm.liveStatus == null || vm.liveStatus!!.startsWith("Live in") -> null
                            else -> vm.liveStatus
                        }
                        if (liveProblem != null) Text(liveProblem, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.error)
                    }
                },
                // Close and Save are icon chips (like Live) so the title gets the room
                navigationIcon = {
                    FilterChip(selected = false, onClick = { close() }, modifier = Modifier.padding(start = 8.dp, end = 4.dp),
                        label = { Icon(UiIcon.CLOSE.vector, "Close", Modifier.size(20.dp)) })
                },
                actions = {
                    // Live and Save are chips like the rest of the app: Live glows green while on, Save glows red
                    // while there are changes to save (the same breathing glow as the noise chips on Home).
                    val canSave = st.bands.isNotEmpty() && (st.genre == null || st.bands.size <= Genre.MAX_BANDS)
                    val needsSave = canSave && st.dirty
                    val glow = breathingGlow("topbar")
                    FilterChip(
                        selected = st.live, enabled = connected || st.live,
                        onClick = { st.live = !st.live; if (!st.live) vm.endLive() },
                        modifier = Modifier.padding(horizontal = 4.dp)
                            .then(if (st.live) Modifier.glowOutline(GLOW_GREEN, glow, body = 32.dp, radius = 8.dp) else Modifier),
                        border = if (st.live) BorderStroke(2.dp, GLOW_GREEN) else FilterChipDefaults.filterChipBorder(
                            enabled = connected, selected = false),
                        label = {
                            Icon(UiIcon.HEADPHONES.vector, when {
                                !connected -> "Hear changes live (connect to the earbuds first)"
                                st.live && vm.liveSlot != null -> "Hear changes live, playing in Custom ${vm.liveSlot}"
                                else -> "Hear changes live"
                            }, Modifier.size(20.dp))
                        },
                    )
                    FilterChip(
                        selected = false, enabled = canSave, onClick = { save() },
                        modifier = Modifier.padding(horizontal = 4.dp)
                            .then(if (needsSave) Modifier.glowOutline(GLOW_RED, glow, body = 32.dp, radius = 8.dp)
                                .semantics { stateDescription = "Not saved" } else Modifier),
                        border = if (needsSave) BorderStroke(2.dp, GLOW_RED) else FilterChipDefaults.filterChipBorder(
                            enabled = canSave, selected = false),
                        label = { Icon(UiIcon.SAVE.vector, "Save", Modifier.size(20.dp)) },
                    )
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(UiIcon.MORE.vector, "More", Modifier.size(22.dp)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Import from a file…") },
                                onClick = { menu = false; importer.launch(arrayOf("*/*")) })
                            DropdownMenuItem(text = { Text("Peak at −1 dB") }, onClick = { menu = false; peakFix() })
                            DropdownMenuItem(text = { Text("Reset") }, enabled = st.soundChanged || !st.isFlat,
                                onClick = { menu = false; askReset = true })
                            DropdownMenuItem(text = { Text("Sample rates…") }, onClick = { menu = false; askRates = true })
                            (if (st.genre != null) RateSet.ALL else st.rateSet)?.let { set ->
                                DropdownMenuItem(text = { Text("Refit to ${set.maxBands} bands…") },
                                    onClick = { menu = false; refit = RefitAsk(set, forced = false) })
                            }
                            if (st.originalName != null) DropdownMenuItem(
                                text = { Text("Delete from library", color = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; askDelete = true })
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        // Warnings sit in a bar at the bottom: appearing or going mid-drag, they'd otherwise push the controls about.
        bottomBar = {
            if (a.problems.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        a.problems.forEach {
                            Text(it, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (a.peakDb > 0) TextButton(onClick = { peakFix() }) { Text("Fix") }
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // The graph stays put while the controls under it scroll, so every change shows on it.
            EqGraph(st.bands.toList(), st.master, sel, draggable = vm.dragDots,
                onSelect = { st.selected = it }, onMove = { i, b -> st.bands[i] = b },
                modifier = Modifier.fillMaxWidth().height(180.dp).padding(horizontal = 12.dp))
            // Peak, master and the band chips belong to the whole preset, so they stay put with the graph too.
            Column(Modifier.padding(horizontal = 12.dp)) {
                ValueControl("Master", "%+.1f dB".format(st.master),
                    pos = (st.master - Steps.MASTER_MIN) / Steps.GAIN_SLIDE, steps = (-Steps.MASTER_MIN / Steps.GAIN_SLIDE).toInt(),
                    onStep = { st.master = Steps.MASTER_MIN + it * Steps.GAIN_SLIDE },
                    onMinus = { st.master = Steps.nudge(st.master, -1, Steps.MASTER_MIN..0.0) },
                    onPlus = { st.master = Steps.nudge(st.master, 1, Steps.MASTER_MIN..0.0) },
                    onExact = { exact = Exact("Master gain (dB)", fmtG(st.master), Steps.MASTER_MIN..0.0) { v -> st.master = r1(v) } },
                    zeroAt = (-Steps.MASTER_MIN / Steps.GAIN_SLIDE).toInt(),
                    note = "Peak %+.1f dB at %s".format(a.peakDb, hz(a.peakHz)).replace('-', '−'), noteWarn = a.peakDb > 0)
                BandChips(st)
            }
            HorizontalDivider()
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Spacer(Modifier.height(0.dp))
                sel?.let { i -> BandPanel(st, i, onExact = { exact = it }) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (askRates) AlertDialog(
        onDismissRequest = { askRates = false },
        title = { Text("Sample rates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (st.genre != null) Text("All four rates · up to ${Genre.MAX_BANDS} bands")
                else for (set in RateSet.entries) {
                    val pick = {
                        if (st.bands.size > set.maxBands) { askRates = false; refit = RefitAsk(set, forced = true) } else st.rates = set.rates
                    }
                    Row(Modifier.fillMaxWidth().clickable(onClick = pick), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = st.rateSet == set, onClick = pick)
                        Text("${set.label} · up to ${set.maxBands} bands")
                    }
                }
                if (st.rateSet == null && st.genre == null) Text("Custom rates: " + st.rates.map { Rates.HZ.getValue(it) }.joinToString(" + ") { khz(it) },
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { askRates = false }) { Text("Done") } },
    )

    exact?.let { e ->
        var text by remember(e) { mutableStateOf(e.text) }
        val v = text.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()
        val ok = v != null && v in e.range
        AlertDialog(
            onDismissRequest = { exact = null },
            title = { Text(e.label) },
            text = {
                OutlinedTextField(text, { text = it }, singleLine = true, isError = !ok,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    supportingText = { Text("${fmtG(e.range.start)} to ${fmtG(e.range.endInclusive)}") })
            },
            confirmButton = { Button(onClick = { e.apply(v!!); exact = null }, enabled = ok) { Text("OK") } },
            dismissButton = { TextButton(onClick = { exact = null }) { Text("Cancel") } },
        )
    }

    if (naming) {
        var text by remember { mutableStateOf(st.name) }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Name") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { Button(onClick = { st.name = text; naming = false }, enabled = text.isNotBlank()) { Text("OK") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }

    refit?.let { ask ->
        var smooth by remember(ask) { mutableStateOf(false) }
        val result = remember(ask, smooth, p) { Fit.refit(p, ask.set.maxBands, ask.set.rates, if (smooth) 2.0 / 3 else 0.0, p.name) }
        AlertDialog(
            onDismissRequest = { refit = null },
            title = { Text("Refit to ${ask.set.maxBands} bands?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ask.forced) Text("${ask.set.label} allows ${ask.set.maxBands} bands; this preset has ${st.bands.size}.")
                    Text("Fits the ${ask.set.maxBands}-band layout" +
                        (if (ask.set.maxBands == 9) " of the Technics app's sliders" else "") +
                        " to the current curve and replaces the bands. The loudest point stays where it is.")
                    Text("Shape within %.1f dB of the current curve.".format(result.shapeErrDb), fontWeight = FontWeight.SemiBold)
                    ResponseCurve(result.preset, Modifier.fillMaxWidth().height(130.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(smooth, { smooth = it })
                        Text("Smooth the curve first (2/3 octave)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    st.replaceBands(result.preset.bands)
                    st.master = result.preset.masterDb; st.rates = ask.set.rates
                    refit = null
                }) { Text("Refit") }
            },
            dismissButton = { TextButton(onClick = { refit = null }) { Text("Cancel") } },
        )
    }

    if (askReset) ResetDialog(st) { askReset = false }
    if (askDiscard) AlertDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text("Discard changes?") },
        confirmButton = { Button(onClick = { askDiscard = false; exit() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep editing") } },
    )
    askOverwrite?.let { name ->
        AlertDialog(
            onDismissRequest = { askOverwrite = null },
            title = { Text("Replace $name?") },
            text = { Text("The library already has a preset called $name.") },
            confirmButton = { Button(onClick = { askOverwrite = null; doSave() }) { Text("Replace") } },
            dismissButton = { TextButton(onClick = { askOverwrite = null }) { Text("Cancel") } },
        )
    }
    if (askDelete) DeletePresetDialog(vm, st.originalName!!, onDeleted = { exit() }) { askDelete = false }
}

/** One chip per band in frequency order (the picked one filled), then + to add a band while there's room. */
@Composable
private fun BandChips(st: EditorState) {
    val sel = st.current
    val order = st.byFreq
    val scroll = rememberScrollState()
    // where each chip sits in the row (left, right), and how wide the visible part is
    val spots = remember { mutableStateMapOf<Int, Pair<Int, Int>>() }
    var view by remember { mutableIntStateOf(0) }
    val margin = with(LocalDensity.current) { 24.dp.roundToPx() }
    // keep the picked chip in view (this row only, so the page doesn't jump): when another band is picked or added,
    // and when dragging moves it past a neighbour
    val at = order.indexOf(sel)
    LaunchedEffect(sel, at, order.size) {
        withFrameNanos { }  // wait for this frame's layout so the chip's new place is known
        val (l, r) = spots[sel] ?: return@LaunchedEffect
        when {
            l < scroll.value -> scroll.animateScrollTo(l - margin)
            r > scroll.value + view -> scroll.animateScrollTo(r - view + margin)
        }
    }
    Row(Modifier.fillMaxWidth().onSizeChanged { view = it.width }.horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in order) key(i) {
            FilterChip(selected = i == sel, onClick = { st.selected = i },
                modifier = Modifier.onPlaced { c -> val x = c.positionInParent().x.toInt(); spots[i] = x to x + c.size.width },
                label = { Text(Steps.chipText(st.bands[i].freq), fontFamily = FontFamily.Monospace) })
        }
        val room = st.bands.size < st.maxBands
        FilterChip(selected = false, enabled = room, onClick = { st.selected = st.addBand() },
            label = { Icon(UiIcon.PLUS.vector, "Add a band (${st.bands.size} of ${st.maxBands})", Modifier.size(18.dp)) })
    }
}

/** The picked band: its region, Reset band and Remove (icons), its type, gain, frequency and width. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandPanel(st: EditorState, i: Int, onExact: (Exact) -> Unit) {
    val b = st.bands[i]
    val region = FreqRegion.of(b.freq)
    val shelf = b.type != BandType.PEAK
    var help by remember { mutableStateOf(false) }
    if (help) ShelfHelp(b) { help = false }
    fun set(nb: Band) { st.bands[i] = nb }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(region.icon.vector, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(region.label, Modifier.padding(start = 10.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                if (shelf) IconButton(onClick = { help = true }, Modifier.size(40.dp)) {
                    Icon(SoundIcon.INFO.vector, "What a shelf does", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                }
                // Reset band and Remove band, as icons on the title row so the panel fits without scrolling
                val back = st.resetTarget(i)
                IconButton(onClick = { back?.let { set(it) } }, Modifier.size(40.dp), enabled = back != null) {
                    Icon(UiIcon.UNDO.vector, "Reset band", Modifier.size(20.dp))
                }
                IconButton(onClick = { st.removeBand(i) }, Modifier.size(40.dp), enabled = st.bands.size > 1) {
                    Icon(UiIcon.TRASH.vector, "Remove band", Modifier.size(20.dp),
                        tint = if (st.bands.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((t, label) in listOf(BandType.PEAK to "Peak", BandType.LOW_SHELF to "Low shelf", BandType.HIGH_SHELF to "High shelf")) {
                    FilterChip(selected = b.type == t, onClick = { set(b.copy(type = t)) }, label = { Text(label) })
                }
            }
            val gainSteps = (2 * Steps.GAIN_MAX / Steps.GAIN_SLIDE).toInt()
            ValueControl("Boost / cut", "%+.1f dB".format(b.gain),
                pos = (b.gain + Steps.GAIN_MAX) / Steps.GAIN_SLIDE, steps = gainSteps,
                onStep = { set(b.copy(gain = Steps.round1(it * Steps.GAIN_SLIDE - Steps.GAIN_MAX))) },
                onMinus = { set(b.copy(gain = Steps.nudge(b.gain, -1, -Steps.GAIN_MAX..Steps.GAIN_MAX))) },
                onPlus = { set(b.copy(gain = Steps.nudge(b.gain, 1, -Steps.GAIN_MAX..Steps.GAIN_MAX))) },
                onExact = { onExact(Exact("${region.label} (${hz(b.freq)}) gain (dB)", fmtG(b.gain), -12.0..12.0) { v -> set(st.bands[i].copy(gain = r1(v))) }) },
                zeroAt = gainSteps / 2)
            ValueControl(if (shelf) "Corner" else "Frequency", hz(b.freq),
                pos = Steps.freqPos(b.freq) - Steps.FREQ_K_MIN, steps = Steps.FREQ_K_MAX - Steps.FREQ_K_MIN,
                onStep = { set(b.copy(freq = Steps.freqAt(it + Steps.FREQ_K_MIN))) },
                onMinus = { set(b.copy(freq = Steps.freqStep(b.freq, -1))) },
                onPlus = { set(b.copy(freq = Steps.freqStep(b.freq, 1))) },
                onExact = { onExact(Exact("Frequency (Hz)", fmtG(b.freq), 20.0..20000.0) { v -> set(st.bands[i].copy(freq = v)) }) })
            ValueControl(if (shelf) "Slope" else "Width", "${Steps.qWords(b.q, shelf)} · Q ${fmtG(b.q)}",
                pos = Steps.qPos(b.q), steps = Steps.Q.lastIndex,
                onStep = { set(b.copy(q = Steps.qAt(it))) },
                onMinus = { set(b.copy(q = Steps.qStep(b.q, -1))) },
                onPlus = { set(b.copy(q = Steps.qStep(b.q, 1))) },
                onExact = { onExact(Exact("Q", fmtG(b.q), 0.1..10.0) { v -> set(st.bands[i].copy(q = v)) }) })
        }
    }
}

/**
 * Reset: back to how the preset was when the editor opened, or every band flat. A new preset starts flat, so
 * there both are the same and only one choice shows. Nothing is saved until Save.
 */
@Composable
private fun ResetDialog(st: EditorState, onDone: () -> Unit) {
    val undo = st.soundChanged && !st.startedFlat
    val flat = !st.isFlat
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Reset this preset?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Nothing is saved until you tap Save, and Close can still throw the changes away.")
                if (undo) Button(onClick = { st.undoChanges(); onDone() }, Modifier.fillMaxWidth()) {
                    Text("Undo my changes")
                }
                if (undo) Text("Back to how it was when you opened it.", style = MaterialTheme.typography.bodySmall)
                if (flat) (if (undo) OutlinedButton(onClick = { st.makeFlat(); onDone() }, Modifier.fillMaxWidth()) { Text("Make it flat") }
                    else Button(onClick = { st.makeFlat(); onDone() }, Modifier.fillMaxWidth()) { Text("Make it flat") })
                if (flat) Text("Every band back to 0 dB, so it starts with no EQ at all.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

private fun shelfSide(b: Band) = when (b.type) { BandType.LOW_SHELF -> "< "; BandType.HIGH_SHELF -> "> "; else -> "" }

/** What a shelf band does and how to set it, in plain words (the ⓘ on a shelf band's row). */
@Composable
private fun ShelfHelp(b: Band, onDone: () -> Unit) {
    val low = b.type == BandType.LOW_SHELF
    val f = hz(b.freq)
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = { TextButton(onClick = onDone) { Text("Got it") } },
        title = { Text(if (low) "Low shelf" else "High shelf") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("The other bands each lift or lower a bump of sound around one frequency. A shelf is different: it " +
                    "moves everything ${if (low) "below" else "above"} $f by the same amount, like a step, all the way " +
                    "to the ${if (low) "deepest bass" else "top of the treble"}.")
                Text(if (low) (if (b.freq < 60) "This one is the deep rumble you feel more than hear. " else "This one is the bass as a whole. ") +
                        "Slide right for a fuller, deeper low end; left if the sound is boomy or muddy." +
                        (if (b.freq < 60) " For punch in drums or bass lines use the bands just above it instead." else "")
                    else "This one is the air and sparkle at the very top. Slide right for a more open, airy sound; left if " +
                        "it sounds hissy or harsh. For sharp voices or cymbals use the bands just below it instead.")
                Text("Small moves go a long way: start with 1 to 3 dB. " + (if (low)
                    "A big boost here makes everything louder in the bass, which can sound boomy or distort when the music is loud."
                    else "Many people hear little above 16 kHz, so a change here can be subtle; that's normal."))
                Text("Corner is where the step is (halfway there at that frequency). Slope is how steep " +
                    "the step is: 0.7 is a smooth, natural slope; higher makes it steeper, with a small bump and dip " +
                    "either side of the step.", style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
