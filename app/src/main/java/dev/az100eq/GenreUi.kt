package dev.az100eq

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.az100eq.core.Genre
import dev.az100eq.core.Preset

/**
 * A genre's icon at [size]: its pictogram, or its word in a rounded box as tall as a pictogram. The word keeps its
 * size whatever the phone's font size, so up to [GenreLook.MAX_WORD] letters always fit a tile.
 */
@Composable
fun GenreGlyph(look: GenreLook, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    val icon = look.icon
    if (icon != null) { Icon(icon.vector, null, modifier.size(size), tint = tint); return }
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier.height(size * 0.82f).border((size.value / 18).dp.coerceAtLeast(1.5.dp), tint, RoundedCornerShape(size * 0.22f))
            .padding(horizontal = size * 0.16f),
        contentAlignment = Alignment.Center,
    ) {
        Text(look.word.orEmpty(), color = tint, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            fontSize = (size.value * 0.42f / fontScale).sp, lineHeight = (size.value * 0.46f / fontScale).sp)
    }
}

/**
 * Make a genre of your own from [from] (a preset), or change [editing] (one of your own): its name, its heading on
 * Home, and its icon, a pictogram or a short word. The icon follows the name until you pick one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreDialog(vm: AppViewModel, from: Preset?, editing: GenreItem?, onDone: () -> Unit) {
    val start = editing?.label ?: from?.let { SimplePrefs.nameFor(it.name) } ?: ""
    var name by remember { mutableStateOf(start) }
    var group by remember { mutableStateOf(editing?.group ?: GenreGroup.suggest(start)) }
    var groupChosen by remember { mutableStateOf(editing != null) }
    var look by remember { mutableStateOf(editing?.look ?: GenreLook.suggest(start)) }
    // the icon follows the name until you choose one yourself
    var chosen by remember { mutableStateOf(editing != null) }
    var wordText by remember { mutableStateOf(look.word ?: GenreLook.firstWord(start) ?: "") }
    val taken = vm.genres.any { it.key != editing?.key && it.label.equals(name.trim(), ignoreCase = true) }
    val ok = name.isNotBlank() && !taken && (look.icon != null || GenreLook.cleanWord(wordText) != null)
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (editing != null) "Edit ${editing.label}" else "New genre") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (from != null && from.bands.size > Genre.MAX_BANDS) Text("${from.name} has ${from.bands.size} bands. A genre plays " +
                    "on every connection, so it can have ${Genre.MAX_BANDS}: it's fitted to ${Genre.MAX_BANDS} when you add it.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                OutlinedTextField(name, {
                    name = it.take(24)
                    if (!chosen) { look = GenreLook.suggest(name); wordText = look.word ?: GenreLook.firstWord(name) ?: "" }
                    if (!groupChosen) group = GenreGroup.suggest(name)
                }, label = { Text("Name, e.g. Action movies") }, singleLine = true, isError = taken,
                    supportingText = if (taken) {{ Text("There's a genre with that name.") }} else null)
                Text("Heading on Home", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (gr in GenreGroup.entries) FilterChip(group == gr, { group = gr; groupChosen = true }, { Text(gr.label) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Icon", style = MaterialTheme.typography.labelLarge)
                    FilterChip(look.icon != null, {
                        chosen = true; if (look.icon == null) look = GenreLook.suggest(name).takeIf { it.icon != null } ?: GenreLook.of(SoundIcon.NOTE)
                    }, { Text("Picture") })
                    FilterChip(look.word != null, {
                        chosen = true
                        // a name whose first word is too long starts with an empty word to type
                        val w = GenreLook.cleanWord(wordText) ?: GenreLook.firstWord(name)
                        wordText = w ?: ""; look = GenreLook(null, w ?: "Aa")
                    }, { Text("Word") })
                }
                if (look.icon != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (ic in GenreLook.PICTURES) {
                        val on = look.icon == ic
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                                .then(if (on) Modifier.background(cs.secondaryContainer) else Modifier)
                                .selectable(on, role = Role.RadioButton) { chosen = true; look = GenreLook.of(ic) }
                                .semantics { contentDescription = ic.label },
                            contentAlignment = Alignment.Center,
                        ) { Icon(ic.vector, null, Modifier.size(28.dp), tint = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant) }
                    }
                } else {
                    OutlinedTextField(wordText, {
                        wordText = it.take(GenreLook.MAX_WORD); chosen = true
                        GenreLook.cleanWord(wordText)?.let { w -> look = GenreLook(null, w) }
                    }, label = { Text("Word, up to ${GenreLook.MAX_WORD} letters") }, singleLine = true)
                }
                // how the tile will look
                Column(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    GenreGlyph(look, 34.dp, cs.onSurfaceVariant)
                    Text(name.trim().ifEmpty { "Name" }, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            Button(enabled = ok, onClick = {
                val l = if (look.icon != null) look else GenreLook(null, GenreLook.cleanWord(wordText)!!)
                if (editing != null) vm.updateGenre(editing, name, group, l)
                else if (from != null) vm.addGenre(name, group, l, from)
                onDone()
            }) { Text(if (editing != null) "Save" else "Add") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
