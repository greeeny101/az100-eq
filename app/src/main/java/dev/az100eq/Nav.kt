package dev.az100eq

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The three pages of the bottom navigation bar. */
enum class Page(val label: String, val icon: UiIcon, val title: String) {
    HOME("Home", UiIcon.HOME, "Earbuds"),
    EQUALISER("Equaliser", UiIcon.EQ, "Equaliser"),
    SETTINGS("Settings", UiIcon.SETTINGS, "Settings"),
}

/**
 * The app: Home, Equaliser and Settings behind a bottom navigation bar. The band editor takes the whole screen
 * while a sound is being edited; closing it comes back to the same page, scrolled where it was.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    vm: AppViewModel, openTechnicsInfo: () -> Unit, requestAssociation: () -> Unit,
    openWatchSettings: () -> Unit, openTechnics: () -> Unit,
) {
    val snack = remember { SnackbarHostState() }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.message = "Bluetooth permission is needed to talk to the earbuds."
    }
    LaunchedEffect(Unit) { perm.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    // kept here so each page keeps its place while another one (or the editor) shows
    val homeScroll = rememberScrollState()
    val eqList = rememberLazyListState()
    val settingsScroll = rememberScrollState()
    LaunchedEffect(vm.message) {
        vm.message?.let { snack.showSnackbar(if (page == Page.HOME) friendlyMessage(it) else it); vm.message = null }
    }

    vm.editing?.let { EditorScreen(vm, it, snack); return }
    BackHandler(enabled = page != Page.HOME) { page = Page.HOME }

    Scaffold(
        topBar = {
            Column {
                // Home has no title bar, so the earbuds, sounds and noise control fit on one screen; the Home tab says where you are.
                if (page != Page.HOME) TopAppBar(title = { Text(page.title) })
                else Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                // Shown while a command runs; same height either way so nothing jumps.
                if (vm.busy != null && vm.conn == Conn.CONNECTED) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                else Spacer(Modifier.height(2.dp))
            }
        },
        bottomBar = {
            NavigationBar {
                for (p in Page.entries) NavigationBarItem(
                    selected = page == p, onClick = { page = p },
                    icon = { Icon(p.icon.vector, null) }, label = { Text(p.label) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        val m = Modifier.padding(pad)
        when (page) {
            Page.HOME -> HomePage(vm, openTechnicsInfo, homeScroll, m)
            Page.EQUALISER -> EqualiserPage(vm, eqList, m)
            Page.SETTINGS -> SettingsPage(vm, settingsScroll, m, openTechnicsInfo, requestAssociation, openWatchSettings, openTechnics)
        }
    }

    vm.pendingImport?.let { imp ->
        val p = imp.preset
        AlertDialog(
            onDismissRequest = { vm.pendingImport = null },
            title = { Text("Import ${imp.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${p.bands.size} bands · master ${"%+.1f".format(p.masterDb)} dB · ${p.rateHz.joinToString(" + ") { khz(it) }}")
                    ResponseCurve(p, Modifier.fillMaxWidth().height(120.dp))
                    if (imp.clash) Text("The library already has a different preset called ${imp.name}.",
                        color = MaterialTheme.colorScheme.error)
                    Text("Adds it to the preset library only; nothing is sent to the earbuds.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (imp.clash) {
                        TextButton(onClick = { vm.confirmImport(keepBoth = false) }) { Text("Replace") }
                        Button(onClick = { vm.confirmImport(keepBoth = true) }) { Text("Keep both") }
                    } else Button(onClick = { vm.confirmImport(keepBoth = false) }) { Text("Import") }
                }
            },
            dismissButton = { TextButton(onClick = { vm.pendingImport = null }) { Text("Cancel") } },
        )
    }
}

/** Settings: the connection, noise control in detail, firmware watch, Quick Settings tiles, the log and about. */
@Composable
fun SettingsPage(
    vm: AppViewModel, scroll: ScrollState, modifier: Modifier, openTechnicsInfo: () -> Unit, requestAssociation: () -> Unit,
    openWatchSettings: () -> Unit, openTechnics: () -> Unit,
) {
    var showLog by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        EarbudsCard(vm, openTechnicsInfo, requestAssociation)
        NoiseCard(vm)
        FirmwareCard(vm, openWatchSettings, openTechnics)
        TilesCard()
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Editor", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Drag bands on the graph", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = vm.dragDots, onCheckedChange = vm::useDragDots)
                }
                Text(if (vm.dragDots) "Drag a band's dot to change its frequency and gain."
                    else "The dots stay small and still; tap one to pick its band, then use the controls below the graph.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("About", style = MaterialTheme.typography.titleMedium)
                Text("AZ100 EQ ${BuildConfig.VERSION_NAME}. Writes your own EQs to Technics EAH-AZ100 earbuds. " +
                    "Not made by or connected with Panasonic or Technics.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide log" else "Show log") }
                if (showLog) Text(vm.log.takeLast(80).joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                if (BuildConfig.DEBUG) TextButton(onClick = vm::dumpPeqKeys, enabled = vm.conn == Conn.CONNECTED && vm.busy == null) {
                    Text("Dump PEQ tables (debug)")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
