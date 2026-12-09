package dev.az100eq

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.az100eq.core.Coef
import dev.az100eq.core.Fit
import dev.az100eq.core.Genre
import dev.az100eq.core.Limits
import dev.az100eq.core.Preset
import dev.az100eq.core.Race
import kotlin.math.log10

/** A file picked with the system file picker: its display name and its text. */
fun readPickedFile(ctx: android.content.Context, uri: android.net.Uri): Pair<String, String> {
    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "imported.toml"
    val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: ""
    return name to text
}

/**
 * Equaliser: what's playing with its curve, the three favourites, the genres, Technics' own sounds and the preset
 * library. Every sound opens the band editor from here.
 */
@Composable
fun EqualiserPage(vm: AppViewModel, list: LazyListState, modifier: Modifier) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf<Pair<Preset, Int>?>(null) }
    fun readPicked(uri: android.net.Uri) = readPickedFile(ctx, uri)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readPicked(uri).let { (name, text) -> vm.offerImport(name, text, "file picker") }
    }
    // Replace a genre with a file: opens the file in the editor as that genre's sound.
    var genreTarget by remember { mutableStateOf<GenreItem?>(null) }
    val genreImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val g = genreTarget; genreTarget = null
        if (uri != null && g != null) readPicked(uri).let { (name, text) -> vm.offerGenreFile(g, name, text) }
    }
    // Save as…: the picked document gets the pending preset's TOML.
    var pendingSave by remember { mutableStateOf<LibraryEntry?>(null) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Export.MIME)) { uri ->
        val e = pendingSave; pendingSave = null
        if (uri != null && e != null) vm.message = try {
            Export.writeDocument(ctx, uri, e.file.readText()); vm.log("saved a copy of ${e.file.name} to $uri"); "Saved ${e.file.name}"
        } catch (x: Exception) { "Couldn't save ${e.file.name}: ${x.message}" }
    }
    val exportDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) vm.message = try {
            val files = vm.library.filter { it.preset != null }.map { it.file }
            val n = Export.exportAll(ctx, tree, files)
            vm.log("exported $n presets to $tree"); "Exported $n presets"
        } catch (x: Exception) { "Export failed: ${x.message}" }
    }

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 12.dp), state = list,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { NowPlayingCard(vm) }
        item { FavouritesCard(vm) }
        item { GenresCard(vm, onReplace = { g -> genreTarget = g; genreImporter.launch(arrayOf("*/*")) }) }
        item { BuiltInCard(vm) }
        item {
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Presets", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = {
                    vm.editing = EditorState.blank(vm.freeName("new_preset"))
                }) { Icon(UiIcon.PLUS.vector, "New preset") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(UiIcon.MORE.vector, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Import…") }, { menu = false; importer.launch(arrayOf("*/*")) })
                        DropdownMenuItem({ Text("Export all…") }, { menu = false; exportDir.launch(null) },
                            enabled = vm.library.isNotEmpty())
                    }
                }
            }
        }
        items(vm.library, key = { it.file.name }) { e ->
            PresetRow(vm, e, onSave = { p, slot -> confirm = p to slot },
                onShare = { ctx.startActivity(Export.shareIntent(ctx, e.file)) },
                onSaveAs = { pendingSave = e; saveAs.launch(e.file.name) })
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    confirm?.let { (p, slot) ->
        val a = analyse(p, vm.codec)
        val current = vm.favourites[slot]?.name ?: "whatever is stored now"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Save to Custom $slot?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Stores ${p.name} in Custom $slot on both earbuds, replacing $current." +
                        if (slot != Genre.SLOT) " It shows as \"${SimplePrefs.nameFor(p.name)}\" on Home." else "")
                    a.problems.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { Button(onClick = { vm.save(p, slot); confirm = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** What a custom slot holds as a preset, from the app's record of saving it (null when this app didn't save it). */
private fun storedPreset(vm: AppViewModel, slot: Int): Preset? {
    val g = vm.genre
    if (slot == Genre.SLOT && g != null) return vm.genrePreset(g)
    val fav = vm.favourites[slot] ?: return null
    return runCatching { Preset.parse(fav.name, fav.toml, Preset.MAX_LIBRARY_BANDS) }.getOrNull()
}

/** An editor for what custom [slot] holds: the genre, the library preset it came from, or a copy of it. */
private fun editorFor(vm: AppViewModel, slot: Int): EditorState? {
    val g = vm.genre
    if (slot == Genre.SLOT && g != null) return EditorState.forGenre(g, vm.genrePreset(g))
    val p = storedPreset(vm, slot) ?: return null
    val lib = vm.library.firstOrNull { it.name == p.name }?.preset
    val same = lib != null && runCatching { lib.encode().contentEquals(p.encode()) }.getOrDefault(false)
    return if (same) EditorState(p.name, lib!!.copy(name = p.name)) else EditorState(null, p.copy(name = vm.freeName(p.name)))
}

/** The sound playing now, with its curve and an Adjust button that opens the band editor on it. */
@Composable
private fun NowPlayingCard(vm: AppViewModel) {
    val mode = vm.status?.mode ?: return
    if (vm.conn != Conn.CONNECTED) return
    val slot = vm.playingSlot()
    val title: String
    val preset: Preset?
    val edit: (() -> EditorState?)?
    if (slot != null) {
        title = vm.genre?.takeIf { slot == Genre.SLOT }?.label ?: vm.names[slot]?.name ?: "Custom $slot"
        preset = storedPreset(vm, slot)
        edit = if (preset != null) { { editorFor(vm, slot) } } else null
    } else {
        title = Race.MODES[mode] ?: "Mode $mode"
        val c = vm.builtIns?.get(mode)
        preset = when {
            c == null -> null
            c.key == null -> Preset("direct", 0.0, emptyList())
            else -> c.decoded?.preset
        }
        edit = c?.decoded?.preset?.let { p -> { EditorState(null, p.copy(name = vm.freeName(vm.builtInBase(mode)))) } }
    }
    // A Technics sound's curve comes from reading the earbuds (read only); do it once, the first time one plays.
    var triedBuiltIns by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(slot, vm.builtIns == null, vm.busy == null) {
        if (slot == null && vm.builtIns == null && vm.busy == null && !triedBuiltIns) { triedBuiltIns = true; vm.readBuiltIns() }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Now playing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (edit != null) Button(onClick = { edit()?.let { vm.editing = it } }) { Text("Adjust") }
            }
            if (preset != null) ResponseCurve(preset, Modifier.fillMaxWidth().height(140.dp))
        }
    }
}

/** A few words when a read-back found something wrong with custom [slot]; null when all is well. */
private fun slotIssue(vm: AppViewModel, slot: Int): String? {
    val c = vm.slotChecks[slot] ?: return null
    return when {
        vm.slotUsesHighRate(slot) == true -> "Too loud and swirling on ${vm.codec}"
        c.partnerSame == false -> "The two earbuds differ"
        c.favouriteMatches == false -> "Not what this app saved there"
        else -> null
    }
}

/** Custom 1–2 (Custom 3 is kept for genres, shown in the Genres card): tap one to play it; ⋮ for its name and icon, or to edit it. */
@Composable
private fun FavouritesCard(vm: AppViewModel) {
    var naming by remember { mutableStateOf<Int?>(null) }
    val connected = vm.conn == Conn.CONNECTED
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Favourites", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                var headMenu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { headMenu = true }) { Icon(UiIcon.MORE.vector, "More for favourites") }
                    DropdownMenu(headMenu, { headMenu = false }) {
                        DropdownMenuItem({ Text("Read back from the earbuds") }, { headMenu = false; vm.checkSlots() },
                            enabled = connected && vm.busy == null)
                    }
                }
            }
            for (slot in 1 until Genre.SLOT) {
                val playing = vm.status?.mode == Race.CUSTOM_MODE[slot]
                val p = storedPreset(vm, slot)
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = playing, enabled = connected && vm.busy == null, role = Role.RadioButton) {
                            if (!playing) vm.playSlot(slot)
                        }
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(vm.icons.getValue(slot).vector, null, Modifier.size(28.dp),
                        tint = if (playing) GLOW_GREEN else MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(vm.names[slot]?.name ?: "Custom $slot", fontWeight = if (playing) FontWeight.Bold else null,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        vm.favourites[slot]?.name?.takeIf { it != vm.names[slot]?.name }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        slotIssue(vm, slot)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                    if (p != null) CurveThumb(p)
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(UiIcon.MORE.vector, "More for Custom $slot") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Name") }, { menu = false; naming = slot })
                            if (p != null) DropdownMenuItem({ Text("Edit") }, { menu = false; editorFor(vm, slot)?.let { vm.editing = it } })
                        }
                    }
                }
            }
        }
    }
    naming?.let { NameDialog(vm, it, onDone = { naming = null }) }
}

/**
 * The genres Home stores in favourite [Genre.SLOT], under the same headings as Home. Tap one for its menu: Edit,
 * Replace with a file…, Back to original (the app's) or Name and icon… and Delete (your own), Hide on / Show on Home.
 * The one picked on Home is highlighted (icon green while it's playing); a small pencil marks your versions of the
 * app's genres; genres hidden on Home are dimmed. A heading's menu hides or shows its whole group.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenresCard(vm: AppViewModel, onReplace: (GenreItem) -> Unit) {
    var askReset by remember { mutableStateOf<GenreItem?>(null) }
    var askDelete by remember { mutableStateOf<GenreItem?>(null) }
    var naming by remember { mutableStateOf<GenreItem?>(null) }
    val groups = vm.genres.groupBy { it.group }.toSortedMap()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) {
            Text("Genres", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (vm.hiddenGenres.isNotEmpty()) Text("Dimmed ones are hidden on Home. Tap one to show it again.",
                Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (vm.genres.none { it.mine }) Text("To add your own, open a preset below and tap Make a genre.",
                Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            for ((group, items) in groups) {
                if (groups.size > 1) Box {
                    var menu by remember { mutableStateOf(false) }
                    val allHidden = items.all { it.key in vm.hiddenGenres }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = "Options for ${group.label}") { menu = true }
                        .padding(start = 8.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(group.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(UiIcon.MORE.vector, null, Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(if (allHidden) "Show all on Home" else "Hide all on Home") },
                            { menu = false; vm.setGenresHidden(items, !allHidden) })
                    }
                }
                for (row in items.chunked(3)) Row(Modifier.fillMaxWidth()) {
                    for (g in row) Box(Modifier.weight(1f)) {
                        var menu by remember { mutableStateOf(false) }
                        val picked = vm.genre?.key == g.key
                        val playing = picked && vm.status?.mode == Race.CUSTOM_MODE[Genre.SLOT]
                        val yours = g.builtIn != null && g.builtIn in vm.changedGenres
                        val hidden = g.key in vm.hiddenGenres
                        Column(
                            Modifier.fillMaxWidth().padding(2.dp).clip(RoundedCornerShape(12.dp))
                                .then(if (picked) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                                .semantics { selected = picked; if (hidden) stateDescription = "Hidden on Home" }
                                .alpha(if (hidden) 0.38f else 1f)
                                .clickable(onClickLabel = "Options for ${g.label}") { menu = true }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                                GenreGlyph(g.look, 28.dp, when {
                                    playing -> GLOW_GREEN
                                    picked -> MaterialTheme.colorScheme.onSecondaryContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                })
                                if (yours) Icon(UiIcon.PENCIL.vector, "Your version", Modifier.size(12.dp).align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                            Text(g.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontWeight = if (picked) FontWeight.Bold else null)
                            if (picked && !vm.genreSlotCurrent(g)) Text("Older copy on earbuds", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error, maxLines = 1)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Edit") }, { menu = false; vm.editing = EditorState.forGenre(g, vm.genrePreset(g)) })
                            DropdownMenuItem({ Text("Replace with a file…") }, { menu = false; onReplace(g) })
                            if (yours) DropdownMenuItem({ Text("Back to original") }, { menu = false; askReset = g })
                            if (g.mine) DropdownMenuItem({ Text("Name and icon…") }, { menu = false; naming = g })
                            DropdownMenuItem({ Text(if (hidden) "Show on Home" else "Hide on Home") },
                                { menu = false; vm.setGenreHidden(g, !hidden) })
                            if (g.mine) DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) },
                                { menu = false; askDelete = g })
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    naming?.let { g -> GenreDialog(vm, from = null, editing = g, onDone = { naming = null }) }
    askReset?.let { g ->
        AlertDialog(
            onDismissRequest = { askReset = null },
            title = { Text("${g.label} back to the original?") },
            text = { Text("Your version of ${g.label} is thrown away and the app's own curve comes back." +
                if (vm.genre?.key == g.key) " The earbuds get it too." else "") },
            confirmButton = { Button(onClick = { vm.resetGenre(g); askReset = null }) { Text("Back to original") } },
            dismissButton = { TextButton(onClick = { askReset = null }) { Text("Cancel") } },
        )
    }
    askDelete?.let { g ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text("Delete ${g.label}?") },
            text = { Text("${g.label} and its sound are removed from the genres. The preset it came from stays." +
                if (vm.genre?.key == g.key) " The earbuds keep playing it in Custom 3 until you pick another genre." else "") },
            confirmButton = { Button(onClick = { vm.deleteGenre(g); askDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { askDelete = null }) { Text("Cancel") } },
        )
    }
}

/** Technics' own sound modes: tap one to play it. Its curve shows in Now playing (read, never written). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuiltInCard(vm: AppViewModel) {
    val enabled = vm.conn == Conn.CONNECTED && vm.busy == null
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Technics sounds", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (mode in Race.BUILT_IN) FilterChip(selected = vm.status?.mode == mode, enabled = enabled,
                    onClick = { vm.playMode(mode) }, label = { Text(Race.MODES.getValue(mode)) })
            }
        }
    }
}

/** A library preset: name, band count and a small curve; tap to open it out with its actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetRow(vm: AppViewModel, e: LibraryEntry, onSave: (Preset, Int) -> Unit, onShare: () -> Unit, onSaveAs: () -> Unit) {
    var makeGenre by remember { mutableStateOf(false) }
    if (makeGenre) e.preset?.let { GenreDialog(vm, from = it, editing = null, onDone = { makeGenre = false }) }
    val sel = vm.selected == e.name
    var askDelete by remember { mutableStateOf(false) }
    if (askDelete) DeletePresetDialog(vm, e.name) { askDelete = false }
    Card(
        Modifier.fillMaxWidth().clickable { vm.selected = if (sel) null else e.name },
        colors = if (sel) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = if (sel) 12.dp else 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val p = e.preset
            // closed: one slim line — name, band count, little curve — and an arrow that turns over when it opens
            val turn by animateFloatAsState(if (sel) 180f else 0f, label = "chevron")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p != null && !sel) Text("${p.bands.size} bands", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (p != null && !sel) CurveThumb(p)
                Icon(UiIcon.CHEVRON_DOWN.vector, if (sel) "Collapse" else "Expand",
                    Modifier.padding(start = 8.dp).size(22.dp).rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (p != null && sel) Text("${p.bands.size} bands", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (p == null) {
                Text(e.error ?: "can't read", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { askDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                return@Column
            }
            if (!sel) return@Column
            val a = remember(p, vm.codec) { analyse(p, vm.codec) }
            ResponseCurve(p, Modifier.fillMaxWidth().height(150.dp))
            a.problems.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (Fit.hasRiskyHighRates(p)) {
                var ask by remember { mutableStateOf(false) }
                FilledTonalButton(onClick = { ask = true }) { Text("Make 48 + 44.1 kHz version") }
                if (ask) TwoRateVersionDialog(vm, p, onDone = { ask = false })
            }
            val connected = vm.conn == Conn.CONNECTED && vm.busy == null
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { vm.editing = EditorState(e.name, p.copy(name = e.name)) }) { Text("Edit") }
                OutlinedButton(onClick = { vm.preview(p) }, enabled = connected && a.canPreview) { Text("Preview") }
            }
            // Custom 3 holds the genre picked on Home, so presets go to 1 or 2
            // saving goes to both earbuds, so it waits while only one is connected
            val oneBud = vm.conn == Conn.CONNECTED && !vm.bothBuds
            Text(if (oneBud) "Save to · $ONE_BUD" else "Save to", style = MaterialTheme.typography.bodySmall,
                color = if (oneBud) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (slot in (1..3).filter { it != Genre.SLOT }) OutlinedButton(onClick = { onSave(p, slot) },
                    enabled = connected && a.canSave && vm.bothBuds,
                    modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                    Text(vm.names[slot]?.name ?: "Custom $slot", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onShare) { Text("Share") }
                TextButton(onClick = onSaveAs) { Text("Save a copy…") }
                TextButton(onClick = { makeGenre = true }) { Text("Make a genre…") }
                TextButton(onClick = { askDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

/** A preset's curve in miniature (±6 dB, growing when the curve goes further), for list rows. */
@Composable
fun CurveThumb(p: Preset, modifier: Modifier = Modifier) {
    val freqs = remember { Coef.logGrid(60) }
    val db = remember(p) { Coef.magnitudeDb(p.bands, p.masterDb, freqs = freqs) }
    val (lo, hi) = graphRange(db)
    val line = MaterialTheme.colorScheme.primary
    val zero = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.size(width = 64.dp, height = 30.dp)) {
        fun x(f: Double) = (log10(f / 20) / 3 * size.width).toFloat()
        fun y(v: Double) = ((hi - v) / (hi - lo) * size.height).toFloat()
        drawLine(zero, Offset(0f, y(0.0)), Offset(size.width, y(0.0)))
        val path = Path()
        freqs.forEachIndexed { i, f -> if (i == 0) path.moveTo(x(f), y(db[i])) else path.lineTo(x(f), y(db[i])) }
        drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
    }
}
