package dev.az100eq

import dev.az100eq.bt.isPartner

import androidx.compose.foundation.layout.size

import androidx.compose.material3.Icon

import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.foundation.layout.PaddingValues

import android.Manifest
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import dev.az100eq.core.Fit
import dev.az100eq.core.Genre
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.az100eq.core.Coef
import kotlin.math.roundToInt
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import dev.az100eq.core.NoiseMode
import dev.az100eq.core.AmbientType
import dev.az100eq.core.fmtG
import dev.az100eq.core.Limits
import dev.az100eq.core.Preset
import dev.az100eq.core.Race
import dev.az100eq.core.Rates
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val associationLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.log("companion association dialog result ${it.resultCode}")
        vm.refreshCodec()
    }

    /** One-time system dialog: lets this app read the phone's Bluetooth codec for the earbuds (getCodecStatus). */
    fun requestAssociation() {
        val addr = vm.earbudAddress() ?: return
        val cdm = getSystemService(CompanionDeviceManager::class.java)
        if (cdm.myAssociations.any { it.deviceMacAddress?.toString().equals(addr, ignoreCase = true) }) {
            vm.log("already associated with $addr"); vm.refreshCodec(); return
        }
        val req = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(addr).build())
            .setSingleDevice(true)
            .build()
        cdm.associate(req, mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                associationLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            override fun onAssociationCreated(info: AssociationInfo) {
                vm.log("associated with ${info.deviceMacAddress}"); vm.refreshCodec()
            }
            override fun onFailure(error: CharSequence?) { vm.log("association failed: $error"); vm.message = "Association failed: $error" }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm.start()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                App(vm, openTechnicsInfo = {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$TECHNICS_PACKAGE")))
                }, requestAssociation = ::requestAssociation, openWatchSettings = ::openWatchSettings,
                    openTechnics = ::openTechnics)
            }
        }
        if (savedInstanceState == null) handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    /** A .toml shared to the app (ACTION_SEND) or opened with it (ACTION_VIEW). */
    private fun handleIncoming(intent: Intent?) {
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("layout_demo", false) == true) { vm.layoutDemo(); return }
        val inc = Export.readIncoming(this, intent ?: return) ?: return
        inc.onSuccess { (name, text) -> vm.offerImport(name, text, intent.action ?: "intent") }
            .onFailure { vm.log("incoming ${intent.action}: ${it.message}"); vm.message = "Can't import: ${it.message}" }
    }

    /** Android's broadcast when the Bluetooth codec or its sample rate changes (e.g. LDAC switched on or off). */
    private val codecReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            vm.log("codec broadcast: ${i.action?.substringAfterLast('.')}")
            vm.refreshCodec()
        }
    }

    override fun onPause() {
        super.onPause()
        CodecReceiver.appVisible = false
        runCatching { unregisterReceiver(codecReceiver) }
    }

    override fun onResume() {
        super.onResume()
        CodecReceiver.appVisible = true
        CodecReceiver.cancel(this) // the app shows the codec warning itself while open
        registerReceiver(codecReceiver, android.content.IntentFilter().apply {
            addAction("android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED") // BluetoothA2dp.ACTION_CODEC_CONFIG_CHANGED (hidden)
            addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
        }, RECEIVER_EXPORTED) // sent by the Bluetooth app, so it must be allowed in
        vm.reloadLibrary()
        vm.refreshCodec()
        vm.reloadFirmwareState()
        vm.autoConnect() // e.g. back from stopping the Technics app
    }

    fun openWatchSettings() {
        val cn = android.content.ComponentName(this, NoticeListener::class.java)
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn.flattenToString())
        runCatching { startActivity(detail) }.onFailure { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    fun openTechnics() {
        vm.releaseForTechnics()
        val i = packageManager.getLaunchIntentForPackage(TECHNICS_PACKAGE)
        if (i == null) vm.message = "The Technics app isn't installed." else startActivity(i)
    }
}

/** Analysis of a preset for the UI: sizes, limits, clipping, codec coverage. */
data class Analysis(
    val previewBytes: Int?, val saveBytes: Int?, val peakDb: Double, val peakHz: Double,
    val decodeErrDb: Double?, val problems: List<String>, val notes: List<String>,
) {
    val canPreview get() = previewBytes != null && previewBytes <= Limits.MAX_MSG
    val canSave get() = saveBytes != null && saveBytes <= Limits.MAX_MSG
}

fun analyse(p: Preset, codec: Codec?): Analysis {
    val problems = ArrayList<String>()
    val notes = ArrayList<String>()
    val freqs = Coef.logGrid(400)
    val mag = Coef.magnitudeDb(p.bands, p.masterDb, freqs = freqs)
    val iPeak = mag.indices.maxBy { mag[it] }
    var preview: Int? = null
    var save: Int? = null
    var err: Double? = null
    try {
        val blob = p.encode()
        preview = Limits.previewBytes(blob)
        save = Limits.saveBytes(1, blob)
        err = p.rates.maxOf { r ->
            val dec = Coef.decodeResponseDb(blob, r, freqs)
            val des = Coef.magnitudeDb(p.bands, p.masterDb, Rates.HZ.getValue(r).toDouble(), freqs)
            dec.indices.maxOf { abs(dec[it] - des[it]) }
        }
        if (preview > Limits.MAX_MSG) problems += "Preview message $preview bytes: over the ${Limits.MAX_MSG}-byte limit " +
            "(931 crashed the earbuds). With ${p.rates.size} sample rates the most is ${Limits.maxBands(p.rates.size, false)} bands."
        else if (save > Limits.MAX_MSG) problems += "Saving needs a $save-byte message (relayed to the second earbud): over " +
            "${Limits.MAX_MSG}. With ${p.rates.size} sample rates you can save ${Limits.maxBands(p.rates.size, true)} bands. Preview works."
        if (err > 0.5) problems += "Fixed-point rounding changes the curve by up to %.2f dB".format(err)
    } catch (e: Exception) {
        problems += e.message ?: e.toString()
    }
    if (mag[iPeak] > 0) problems += "Response peaks at %+.1f dB: loud passages may clip. Lower the master gain by about %.1f dB."
        .format(mag[iPeak], mag[iPeak])
    if (Fit.hasRiskyHighRates(p)) problems += "Has 96 kHz filters with ${p.bands.size} bands: on LDAC 96 kHz the earbuds played " +
        "13-band ones too loud, with a swirling sound (9-band ones, Technics' too, played fine). Make a 48 + 44.1 kHz version."
    val missing = listOf(2, 1).filter { it !in p.rates }.map { Rates.HZ.getValue(it) }
    if (missing.isNotEmpty()) notes += "No filters for ${missing.joinToString { khz(it) }}: AAC/SBC at that rate plays a wrong curve."
    val rate = codec?.rateHz
    if (rate != null && rate !in p.rateHz && Rates.idForHz(rate)?.let { it in Rates.HIGH } != true)
        problems += "The phone is streaming ${codec} right now and this preset has no ${khz(rate)} filters: it would play a wrong curve."
    if (p.bands.size != Limits.APP_BANDS) notes += "${p.bands.size} bands: the Technics app's sliders can't show it. Selecting " +
        "the slot there is safe, but touching a slider plays its old 9-slider EQ, and leaving that screen saves it over the slot."
    return Analysis(preview, save, mag[iPeak], freqs[iPeak], err, problems, notes)
}

fun khz(hz: Int) = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(hz / 1000.0)

@Composable
fun EarbudsCard(vm: AppViewModel, openTechnicsInfo: () -> Unit, requestAssociation: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Earbuds", style = MaterialTheme.typography.titleMedium)
            val st = vm.status
            when (vm.conn) {
                Conn.CONNECTED -> {
                    Text("Connected. Sound mode: ${st?.mode?.let { Race.MODES[it] ?: "mode $it" } ?: "?"}")
                    if (st != null) {
                        Text("Partner earbud: ${if (isPartner(st.partner)) "connected" else "not available"}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Firmware: ${st.fwAgent ?: "?"} / ${st.fwPartner ?: "?"}", style = MaterialTheme.typography.bodySmall)
                        vm.battery?.let { b ->
                            fun pc(v: Int?) = v?.let { "$it%" } ?: "?"
                            Text("Battery: left ${pc(b.left)} · right ${pc(b.right)} · case ${pc(b.case)}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Conn.CONNECTING -> Text("Connecting…")
                Conn.DISCONNECTED -> Text("Not connected")
            }
            Text("Phone codec: ${vm.codec ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
            vm.playingSlot()?.takeIf { vm.conn == Conn.CONNECTED && vm.slotUsesHighRate(it) == true }?.let { slot ->
                CodecWarning(vm, slot)
            }
            if (vm.needsAssociation) {
                Text("To warn when the playing preset has 96 kHz filters with too many bands while the phone streams LDAC 96 kHz, Android needs you to " +
                    "link this app to the earbuds once.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = requestAssociation) { Text("Allow codec check") }
            }
            vm.busy?.let { Text("$it…", color = MaterialTheme.colorScheme.primary) }
            vm.connError?.let {
                Text("Couldn't open the earbuds' control channel ($it).", color = MaterialTheme.colorScheme.error)
                Text("Only one app can hold it. If the Technics app is running, force-stop it (App info → Force stop) and " +
                    "connect again. It restarts by itself when Bluetooth reconnects.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = openTechnicsInfo) { Text("Technics app info") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.conn == Conn.CONNECTED) {
                    Button(onClick = vm::refresh, enabled = vm.busy == null) { Text("Refresh") }
                    OutlinedButton(onClick = vm::disconnect, enabled = vm.busy == null) { Text("Disconnect") }
                } else {
                    Button(onClick = vm::connect, enabled = vm.busy == null) { Text("Connect") }
                }
            }
        }
    }
}

/** Offers to add the two Quick Settings tiles (Android asks the user; the app never edits the panel itself). */
@Composable
fun TilesCard() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var result by remember { mutableStateOf<String?>(null) }
    fun add(cls: Class<*>, label: String, icon: Int) {
        val sbm = ctx.getSystemService(android.app.StatusBarManager::class.java)
        sbm.requestAddTileService(android.content.ComponentName(ctx, cls), label,
            android.graphics.drawable.Icon.createWithResource(ctx, icon), ctx.mainExecutor) { code ->
            result = when (code) {
                android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "$label tile added."
                android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "$label tile is already there."
                android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "$label tile not added."
                else -> "Android couldn't add the $label tile (code $code)."
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Quick Settings tiles", style = MaterialTheme.typography.titleMedium)
            Text("Switch favourites or noise control from the pull-down panel, without opening the app. Each tap steps " +
                "to the next one. They can't reach the earbuds while the Technics app is open.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { add(FavouriteTile::class.java, "EQ favourite", R.drawable.ic_tile_eq) }) { Text("Add EQ tile") }
                OutlinedButton(onClick = { add(NoiseTile::class.java, "Noise control", R.drawable.ic_tile_noise) }) { Text("Add noise tile") }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoiseCard(vm: AppViewModel) {
    if (vm.conn != Conn.CONNECTED) return
    val n = vm.noise
    val enabled = vm.busy == null
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Noise control", style = MaterialTheme.typography.titleMedium)
            if (n == null) {
                Text("The earbuds didn't report their noise control.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = vm::refreshNoise, enabled = enabled) { Text("Read again") }
                return@Column
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in NoiseMode.entries) FilterChip(
                    selected = n.mode == m, enabled = enabled,
                    onClick = { vm.setNoise(m, n.ncLevel, n.ambientLevel) }, label = { Text(m.label) },
                )
            }
            when (n.mode) {
                NoiseMode.NOISE_CANCELLING -> {
                    if (n.adaptive != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Adaptive (the earbuds set the level)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = n.adaptive, enabled = enabled, onCheckedChange = { vm.setAdaptiveAnc(it) })
                    }
                    if (n.adaptive != true) LevelSlider("Noise cancelling", n.ncLevel, enabled) { vm.setNoise(n.mode, it, n.ambientLevel) }
                }
                NoiseMode.AMBIENT -> {
                    LevelSlider("Ambient sound", n.ambientLevel, enabled) { vm.setNoise(n.mode, n.ncLevel, it) }
                    if (n.ambientType != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (t in AmbientType.entries) FilterChip(
                                selected = n.ambientType == t, enabled = enabled,
                                onClick = { if (n.ambientType != t) vm.setAmbientType(t) }, label = { Text(t.label) },
                            )
                        }
                        Text(n.ambientType.about, style = MaterialTheme.typography.bodySmall)
                    }
                }
                NoiseMode.OFF -> {}
            }
            vm.touch?.let { (gestures, cycle) ->
                val how = if (gestures.isEmpty()) "No touch gesture on your earbuds changes noise control (set one in the " +
                    "Technics app under Customize buttons)."
                else "Touch controls: " + gestures.joinToString("; ") +
                    (cycle?.let { c -> if (gestures.any { "switch" in it }) " (cycles ${c.joinToString(" → ")})" else "" } ?: "") + "."
                Text(how, style = MaterialTheme.typography.bodySmall)
            }
            Text("Same commands as the Technics app. Changes made with the earbuds' touch controls show up here " +
                "while connected.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = vm::refreshNoise, enabled = enabled) { Text("Read again") }
        }
    }
}

/** A 1–100 level; sent when the finger lifts. */
@Composable
private fun LevelSlider(label: String, level: Int, enabled: Boolean, onSet: (Int) -> Unit) {
    var v by remember(level) { mutableStateOf(level.toFloat()) }
    Text("$label level: ${v.roundToInt()}", style = MaterialTheme.typography.bodyMedium)
    Slider(value = v, onValueChange = { v = it }, valueRange = 1f..100f, enabled = enabled,
        onValueChangeFinished = { if (v.roundToInt() != level) onSet(v.roundToInt()) })
}

/** The favourite playing now has its own LDAC 96 / 88.2 kHz filters with more than 9 bands, which the earbuds play too loud and swirling. */
@Composable
fun CodecWarning(vm: AppViewModel, slot: Int) {
    val c = vm.slotChecks[slot] ?: return
    val codec = vm.codec ?: return
    val src = c.matches.firstNotNullOfOrNull { n -> vm.library.firstOrNull { it.name == n }?.preset }
    val ok = (1..3).filter { it != slot && vm.slotUsesHighRate(it) == false }
    var ask by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Custom $slot${src?.let { " (${it.name})" } ?: ""} has ${c.bands}-band ${khz(codec.rateHz!!)} filters. On $codec the " +
            "earbuds play these too loud, with a swirling sound.", color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.SemiBold)
        Text((if (ok.isNotEmpty()) "${ok.joinToString(" or ") { "Custom $it" }} ${if (ok.size == 1) "plays" else "play"} right. " else "") +
            "Or save a 48 + 44.1 kHz version of this preset to the slot, or switch the phone to AAC.",
            color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
        if (src != null && Fit.hasRiskyHighRates(src)) OutlinedButton(onClick = { ask = true }) { Text("Make 48 + 44.1 kHz version") }
    }
    if (ask && src != null) TwoRateVersionDialog(vm, src, onDone = { ask = false })
}

/** Asks before removing [name] from the library (the editor's "Delete from library" uses it too). */
@Composable
fun DeletePresetDialog(vm: AppViewModel, name: String, onDeleted: () -> Unit = {}, onDone: () -> Unit) {
    val inSlots = (1..3).filter { vm.favourites[it]?.name == name }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Delete $name?") },
        text = {
            Text("Removes it from the app's preset list for good (Share or Save a copy first to keep it). " +
                if (inSlots.isEmpty()) "Anything already stored in the earbuds stays there."
                else "It stays in Custom ${inSlots.joinToString(" and ")} on the earbuds.")
        },
        confirmButton = {
            Button(onClick = { vm.deleteFromLibrary(name); onDone(); onDeleted() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

/** One tap from a preset with 96 kHz filters to the same curve without them (they play too loud and swirling on LDAC). */
@Composable
fun TwoRateVersionDialog(vm: AppViewModel, src: Preset, onDone: () -> Unit) {
    val name = remember(src) { vm.freeName(PresetStore.safeName("${src.name}_2rate")) }
    val p = remember(src) { Fit.withoutHighRates(src, name) }
    val same = remember(p) { vm.libraryMatch(p) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("48 + 44.1 kHz version of ${src.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Same ${src.bands.size} bands and master gain, without the 96 kHz filters. On LDAC 96 kHz the earbuds " +
                    "played 13-band 96 kHz filters too loud, with a swirling sound; without them the same curve played right.")
                ResponseCurve(p, Modifier.fillMaxWidth().height(130.dp))
                if (same != null) Text("Your library already has exactly this: $same.", fontWeight = FontWeight.SemiBold)
                else Text("Saved to the library as $name; nothing is sent to the earbuds.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (same != null) Button(onClick = { vm.selected = same; onDone() }) { Text("Show $same") }
                else {
                    TextButton(onClick = { vm.editing = EditorState(null, p); onDone() }) { Text("Edit first") }
                    Button(onClick = { vm.saveToLibrary(p); vm.message = "Saved $name"; onDone() }) { Text("Save") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@Composable
fun ResponseCurve(p: Preset, modifier: Modifier) {
    val freqs = remember(p) { Coef.logGrid(300) }
    val db = remember(p) { Coef.magnitudeDb(p.bands, p.masterDb, freqs = freqs) }
    val (lo, hi) = graphRange(db)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val line = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surface
    val clip = MaterialTheme.colorScheme.error
    Canvas(modifier.background(bg)) {
        fun x(f: Double) = (log10(f / 20) / 3 * size.width).toFloat()
        fun y(v: Double) = ((hi - v) / (hi - lo) * size.height).toFloat()
        for (f in listOf(100.0, 1000.0, 10000.0)) drawLine(grid, Offset(x(f), 0f), Offset(x(f), size.height))
        var v = lo
        while (v <= hi) { drawLine(grid, Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = if (v == 0.0) 3f else 1f); v += if (hi - lo <= 12) 3 else 6 }
        val path = Path()
        freqs.forEachIndexed { i, f -> if (i == 0) path.moveTo(x(f), y(db[i])) else path.lineTo(x(f), y(db[i])) }
        drawPath(path, line, style = Stroke(width = 4f))
        db.forEachIndexed { i, d -> if (d > 0) drawCircle(clip, 3f, Offset(x(freqs[i]), y(d))) }
    }
}

@Composable
fun FirmwareCard(vm: AppViewModel, openWatchSettings: () -> Unit, openTechnics: () -> Unit) {
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { openWatchSettings() }
    val change = vm.fwChange
    Card(
        Modifier.fillMaxWidth(),
        colors = if (change != null) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Firmware", style = MaterialTheme.typography.titleMedium)
            val fmt = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
            Text(vm.knownFw?.let { "Last seen: ${it.version} (since ${fmt.format(java.util.Date(it.since))})" }
                ?: "Not read yet: connect once.", style = MaterialTheme.typography.bodySmall)
            if (change != null) {
                Text("Firmware changed: ${change.first} → ${change.second}", fontWeight = FontWeight.Bold)
                Text("Your custom slots compared with how they were before:", style = MaterialTheme.typography.bodySmall)
                for (r in vm.slotReports) {
                    val what = when (r.state) {
                        dev.az100eq.core.Firmware.SlotState.SAME -> "unchanged ✓"
                        dev.az100eq.core.Firmware.SlotState.CHANGED -> "CHANGED" + (r.nowName?.let { " (now $it)" } ?: "")
                        dev.az100eq.core.Firmware.SlotState.PARTNER_DIFFERS -> "the two earbuds now differ"
                        dev.az100eq.core.Firmware.SlotState.NO_BASELINE -> "no earlier copy to compare with"
                        dev.az100eq.core.Firmware.SlotState.UNREADABLE -> "couldn't be read"
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Custom ${r.slot}: $what", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        if (r.restoreName != null) OutlinedButton(onClick = { vm.resaveAfterUpdate(r) },
                            enabled = vm.conn == Conn.CONNECTED && vm.busy == null) { Text("Re-save ${r.restoreName}", fontSize = 12.sp) }
                    }
                }
                Text("The limits this app uses (851-byte messages, 15 bands, the rate sets) were measured on ${change.first}. " +
                    "Until they're re-tested, preview a preset before saving it and listen for crackling.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = vm::acknowledgeFirmware, enabled = vm.conn == Conn.CONNECTED && vm.busy == null) {
                    Text("Done: remember ${change.second}")
                }
            }
            if (vm.watchEnabled) {
                Text("Watching the Technics app's firmware notices.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Get a reminder to check your favourites when the Technics app announces or installs an update " +
                    "(needs notification access; this app only reads the Technics app's firmware notices).",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notification access") }
            }
            vm.lastNotice?.let { n ->
                val t = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(n.at))
                Text("Last Technics notice ($t): ${n.notice.label}" + (listOfNotNull(n.title, n.text).joinToString(": ").let { if (it.isEmpty()) "" else " · $it" }),
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = openTechnics) { Text("Open the Technics app to update") }
            Text("Opening it hands the earbuds' control channel to the Technics app. Afterwards, force-stop it and " +
                "connect here: the check runs on connect.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
