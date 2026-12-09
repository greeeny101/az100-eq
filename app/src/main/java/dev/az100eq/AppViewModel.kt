package dev.az100eq

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.az100eq.bt.EarbudStatus
import dev.az100eq.bt.Earbuds
import dev.az100eq.bt.Link
import dev.az100eq.bt.StepFailed
import dev.az100eq.bt.isPartner
import dev.az100eq.core.AmbientType
import dev.az100eq.core.Apo
import dev.az100eq.core.BuiltIn
import dev.az100eq.core.Firmware
import dev.az100eq.core.Fit
import dev.az100eq.core.Genre
import dev.az100eq.core.Limits
import dev.az100eq.core.NoiseMode
import dev.az100eq.core.NoiseState
import dev.az100eq.core.Preset
import dev.az100eq.core.Race
import dev.az100eq.core.Coef
import dev.az100eq.core.Rates
import dev.az100eq.core.hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

const val TAG = "AZ100EQ"

/** Why saving to the earbuds is held: one earbud alone can't pass a save on to the other. */
const val ONE_BUD = "Put both earbuds in to save"
const val TECHNICS_PACKAGE = "com.panasonic.technicsaudioconnect"

enum class Conn { DISCONNECTED, CONNECTING, CONNECTED }

data class Codec(val name: String, val rateHz: Int?) {
    override fun toString() = name + (rateHz?.let { " %.1f kHz".format(it / 1000.0).replace(".0 ", " ") } ?: "")
}

/** A built-in mode's own EQ as read from the earbuds. */
data class BuiltInCurve(val mode: Int, /** Coefficient NVKey, null = no EQ (Direct). */ val key: Int?, val decoded: BuiltIn.Decoded?)

/** What a custom slot holds, from reading it back and matching against the library. [rates]: the sample-rate ids it has filters for (Rates). */
data class SlotCheck(
    val bytes: Int, val matches: List<String>, val favouriteMatches: Boolean?, val partnerSame: Boolean?,
    val rates: List<Int>? = null,
    /** Bands in the stored coefficients (from the first rate block). */
    val bands: Int? = null,
)

@SuppressLint("MissingPermission")
class AppViewModel(app: Application) : AndroidViewModel(app) {
    companion object {
        /** Busy label prefix while a genre is being stored (the simple screen shows "Putting <genre> on your earbuds…"). */
        const val STORE_GENRE = "Store genre "
    }

    val store = PresetStore(app)
    private val btManager = app.getSystemService(BluetoothManager::class.java)
    private val mutex = Mutex()
    private var link: Link? = null
    private var earbuds: Earbuds? = null
    private var device: BluetoothDevice? = null
    private var a2dp: BluetoothA2dp? = null

    var conn by mutableStateOf(Conn.DISCONNECTED); private set
    var connError by mutableStateOf<String?>(null); private set
    var status by mutableStateOf<EarbudStatus?>(null); private set

    /**
     * Both earbuds are reachable, so a save can go to both. Read at connect and kept current from the earbuds' own
     * GET_PARTNER indications (00 00 when the second earbud goes, 05 06 when it's back). Saves need it; switching
     * sound, noise control and live preview don't.
     */
    val bothBuds: Boolean get() = isPartner(status?.partner)
    /** The latest GET_PARTNER indication; one that comes while the status is being read wins over that read. */
    @Volatile private var partnerNews: ByteArray? = null
    var codec by mutableStateOf<Codec?>(null); private set
    var library by mutableStateOf<List<LibraryEntry>>(emptyList()); private set
    var favourites by mutableStateOf<Map<Int, Favourite>>(emptyMap()); private set
    var slotChecks by mutableStateOf<Map<Int, SlotCheck>>(emptyMap()); private set
    var selected by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)
    /** getCodecStatus needs a Companion Device association with the earbuds (Android says so in the exception). */
    var needsAssociation by mutableStateOf(false); private set
    /** The preset being edited (null = library screen). */
    var editing by mutableStateOf<EditorState?>(null)
    /** Custom slot that live editing is playing into, null when not live. */
    var liveSlot by mutableStateOf<Int?>(null); private set
    /** Touch gestures that change noise control, and the modes "switch" cycles through (null = not read). */
    var touch by mutableStateOf<Pair<List<String>, List<String>?>?>(null); private set

    private val simplePrefs = SimplePrefs(app)
    /** Friendly names of Custom 1–3 for the simple screen and the tile (only those set). */
    var names by mutableStateOf(simplePrefs.names()); private set

    /** Icons of Custom 1–3 on the simple screen. */
    var icons by mutableStateOf(simplePrefs.icons()); private set

    /** The editor graph's band dots can be dragged (Settings). */
    var dragDots by mutableStateOf(simplePrefs.dragDots); private set

    fun useDragDots(on: Boolean) { simplePrefs.dragDots = on; dragDots = on }


    /** Every genre: the app's, then your own. */
    var genres by mutableStateOf(GenreItem.BUILT_IN + simplePrefs.myGenres()); private set

    /** The genre stored in Genre.SLOT (null: that slot holds something else). */
    var genre by mutableStateOf(simplePrefs.genreKey?.let { k -> genres.firstOrNull { it.key == k } }); private set

    private val genreStore = GenreStore(app)

    /** Keys of the genres left off Home's grid; the Equaliser page still lists them, dimmed. */
    var hiddenGenres by mutableStateOf(simplePrefs.hiddenGenres); private set

    fun setGenreHidden(g: GenreItem, hidden: Boolean) = setGenresHidden(listOf(g), hidden)

    /** Hide or show several genres on Home at once (a whole group). */
    fun setGenresHidden(gs: List<GenreItem>, hidden: Boolean) {
        val keys = gs.map { it.key }.toSet()
        simplePrefs.hiddenGenres = if (hidden) hiddenGenres + keys else hiddenGenres - keys
        hiddenGenres = simplePrefs.hiddenGenres
        log("genres ${gs.joinToString { it.label }}: ${if (hidden) "hidden on" else "shown on"} Home")
    }

    /** The app's genres you have your own version of (the rest play the app's own curve). */
    var changedGenres by mutableStateOf(genreStore.changed()); private set

    /** [g]'s current sound: your version if there is one, else the app's. */
    fun genrePreset(g: GenreItem) = genreStore.preset(g)

    /** Whether Genre.SLOT holds [g] as it is now (false after an edit until it's stored again). */
    fun genreSlotCurrent(g: GenreItem) = genre?.key == g.key && favourites[Genre.SLOT]?.blobHex == genrePreset(g).encode().hex()

    /** Play [g]: from Genre.SLOT when it's already there as it is now, else store it there first (a few seconds). */
    fun playGenre(g: GenreItem) {
        if (genreSlotCurrent(g)) { playSlot(Genre.SLOT); return }
        // anything else means storing it in favourite 3, which needs both earbuds
        if (!bothBuds) { message = "$ONE_BUD (${g.label} has to be stored on both first)."; return }
        val p = genrePreset(g)
        if (p.bands.isEmpty()) { message = "${g.label} has no sound yet. Edit it first."; return }
        op(STORE_GENRE + g.label) {
            doSave(p, Genre.SLOT)
            message = "Now playing ${g.label}"
        }
    }

    /** Keep [p] as [g]'s sound (from the editor). */
    fun saveGenre(g: GenreItem, p: Preset) {
        genreStore.set(g, p)
        changedGenres = genreStore.changed()
        log("genre ${g.label}: ${if (g.mine) "sound" else "your version"} saved (${p.bands.size} bands, master ${p.masterDb} dB)")
        genreChanged(g, if (g.mine) "Saved ${g.label}." else "Saved your ${g.label}.")
    }

    /** A file picked to replace [g]: opens it in the editor as [g]'s sound (Save keeps it; more than 9 bands get refitted). */
    fun offerGenreFile(g: GenreItem, name: String, raw: String) {
        val p = readPresetFile(name, raw) ?: return
        log("genre ${g.label}: file $name opened (${p.bands.size} bands)")
        editing = EditorState.forGenre(g, genrePreset(g), p)
    }

    /**
     * A file the user picked, as a preset named after the file: an AZ100 EQ TOML preset or an AutoEQ / Equalizer APO
     * text. Null (with a message saying why) when it's neither.
     */
    fun readPresetFile(name: String, raw: String): Preset? {
        val text = if (raw.endsWith("\n")) raw else raw + "\n"
        val base = PresetStore.safeName(name.removeSuffix(".txt"))
        val apo = Apo.looksLike(text)
        return try { if (apo) Apo.parse(base, text) else Preset.parse(base, text) } catch (e: Exception) {
            log("file $name refused: ${e.message}")
            message = if (apo) "Can't use $name: ${e.message}" else "Can't use $name: not an AZ100 EQ preset (${e.message})"
            null
        }
    }

    /** Back to the app's own curve for [g]. */
    fun resetGenre(g: GenreItem) {
        genreStore.reset(g)
        changedGenres = genreStore.changed()
        log("genre ${g.label}: back to the app's curve")
        genreChanged(g, "${g.label} is back to the original.")
    }

    /**
     * A new genre of your own called [label], with [p]'s sound. A preset with more bands than a genre can have is
     * fitted to [Genre.MAX_BANDS] first. Returns the new genre.
     */
    fun addGenre(label: String, group: GenreGroup, look: GenreLook, p: Preset): GenreItem {
        val g = GenreItem(GenreItem.nextKey(genres.map { it.key }), label.trim(), "Your genre, from ${p.name}", group, look, null)
        val sound = if (p.bands.size <= Genre.MAX_BANDS) p else Fit.refit(p, Genre.MAX_BANDS, Rates.ORDER).let { r ->
            log("genre ${g.label}: ${p.name} fitted to ${Genre.MAX_BANDS} bands (shape within %.1f dB)".format(r.shapeErrDb))
            r.preset
        }
        simplePrefs.putMyGenre(g)
        genreStore.set(g, sound)
        genres = GenreItem.BUILT_IN + simplePrefs.myGenres()
        log("genre ${g.label} added (${g.group.label}, ${g.look.icon?.label ?: "word " + g.look.word}) from ${p.name}")
        message = "Added ${g.label} to the genres" + (if (sound !== p) ", fitted to ${Genre.MAX_BANDS} bands." else ".")
        return g
    }

    /** New name, group or look for [g] (one of your own); its sound stays. */
    fun updateGenre(g: GenreItem, label: String, group: GenreGroup, look: GenreLook) {
        val n = g.copy(label = label.trim(), group = group, look = look)
        simplePrefs.putMyGenre(n)
        genres = GenreItem.BUILT_IN + simplePrefs.myGenres()
        if (genre?.key == g.key) {
            genre = n
            simplePrefs.setName(Genre.SLOT, SimplePrefs.Name(n.label, n.about)); names = simplePrefs.names()
            Remote.refreshTiles(getApplication())
        }
        log("genre ${g.label}: now ${n.label} (${n.group.label}, ${n.look.icon?.label ?: "word " + n.look.word})")
    }

    /** Delete [g] (one of your own). If it's in Genre.SLOT the sound stays there, just no longer as a genre. */
    fun deleteGenre(g: GenreItem) {
        require(g.mine)
        genreStore.reset(g)
        simplePrefs.removeMyGenre(g.key)
        if (g.key in hiddenGenres) { simplePrefs.hiddenGenres = hiddenGenres - g.key; hiddenGenres = simplePrefs.hiddenGenres }
        genres = GenreItem.BUILT_IN + simplePrefs.myGenres()
        if (genre?.key == g.key) {
            genre = null; simplePrefs.genreKey = null
            simplePrefs.setName(Genre.SLOT, null); names = simplePrefs.names()
            Remote.refreshTiles(getApplication())
        }
        log("genre ${g.label} deleted")
        message = "Deleted ${g.label}."
    }

    /** After [g] changed: when it's the one in Genre.SLOT, store the new version now if connected, else on the next pick. */
    private fun genreChanged(g: GenreItem, done: String) {
        if (genre?.key != g.key) { message = done; return }
        if (conn == Conn.CONNECTED && busy == null) playGenre(g)
        else message = "$done The earbuds get it next time you pick ${g.label}."
    }

    /** After a save to Genre.SLOT: name it after the genre, or drop the genre name when something else went in. */
    private fun genreSlotSaved(p: Preset) {
        val g = genres.firstOrNull { it.presetName == p.name }
        val was = genre
        simplePrefs.genreKey = g?.key
        genre = g
        if (g != null) {
            simplePrefs.setName(Genre.SLOT, SimplePrefs.Name(g.label, g.about))
            g.look.icon?.let { simplePrefs.setIcon(Genre.SLOT, it) } ?: simplePrefs.clearIcon(Genre.SLOT)
        } else if (was != null) {
            simplePrefs.setName(Genre.SLOT, null)
            simplePrefs.clearIcon(Genre.SLOT)
        }
        names = simplePrefs.names(); icons = simplePrefs.icons()
        log("custom ${Genre.SLOT}: " + (g?.let { "genre ${it.label}" } ?: "no longer a genre"))
        Remote.refreshTiles(getApplication())
    }

    fun setName(slot: Int, n: SimplePrefs.Name?) {
        simplePrefs.setName(slot, n); names = simplePrefs.names()
        log("simple-screen name for Custom $slot: ${n?.let { "${it.name} (${it.about})" } ?: "cleared"}")
        Remote.refreshTiles(getApplication())
    }

    /** Whether the phone has the earbuds' audio connected (null when unknown). */
    fun earbudsAudioConnected(): Boolean? {
        val proxy = a2dp ?: return null
        return runCatching { proxy.connectedDevices.any { (it.name ?: "").contains("AZ100", ignoreCase = true) } }.getOrNull()
    }

    /** Connect when idle and not connected (simple screen: on open and on return to the app). */
    fun autoConnect() {
        val ok = getApplication<Application>().checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (ok && conn == Conn.DISCONNECTED && busy == null) connect()
    }

    /**
     * Debug builds only: pretend to be connected (battery, Custom 1 playing, noise cancelling) so the pages can be
     * checked on an emulator, which has no earbuds. Started with `adb shell am start -n dev.az100eq/.MainActivity
     * --ez layout_demo true`. Nothing is sent anywhere; tapping a sound in this state does nothing useful.
     */
    fun layoutDemo() {
        if (!BuildConfig.DEBUG) return
        log("layout demo: pretending to be connected")
        conn = Conn.CONNECTED
        connError = null
        // one ring of each colour: green, yellow, red
        battery = dev.az100eq.bt.Battery(left = 85, right = 40, case = 15, agentRight = false)
        status = EarbudStatus(Race.CUSTOM_MODE.getValue(1), byteArrayOf(0x05, 0x06), "demo", "demo", emptyMap())
        noise = NoiseState(NoiseMode.NOISE_CANCELLING, 50, 50, adaptive = false)
    }

    /** Battery levels as last read or announced (null = not read). */
    var battery by mutableStateOf<dev.az100eq.bt.Battery?>(null); private set

    /** Noise control as last read or set (null = not read / not answered). */
    var noise by mutableStateOf<NoiseState?>(null); private set

    /** Set noise control: [mode] with both levels (the earbuds keep both; the Technics app always sends both). */
    fun setNoise(mode: NoiseMode, ncLevel: Int, ambientLevel: Int) = op("Noise: ${mode.label}") {
        earbuds!!.setNoise(mode, ncLevel, ambientLevel)
        noise = earbuds!!.readNoise()
        log("noise control now: $noise")
        if (noise?.mode != mode) message = "The earbuds didn't switch to ${mode.label} (they report ${noise?.mode?.label ?: "nothing"})."
    }

    fun setAdaptiveAnc(on: Boolean) = op("Adaptive ANC ${if (on) "on" else "off"}") {
        earbuds!!.setAdaptiveAnc(on)
        noise = earbuds!!.readNoise()
        log("noise control now: $noise")
    }

    fun setAmbientType(type: AmbientType) = op("Ambient: ${type.label}") {
        earbuds!!.setAmbientType(type)
        noise = earbuds!!.readNoise()
        log("noise control now: $noise")
        if (noise?.ambientType != type) message = "The earbuds didn't switch to ${type.label} (they report ${noise?.ambientType?.label ?: "nothing"})."
    }

    fun refreshNoise() = op("Read noise control") { noise = earbuds!!.readNoise(); log("noise control: $noise") }

    /** The built-in modes' own EQs as read from the earbuds (null until read). */
    var builtIns by mutableStateOf<Map<Int, BuiltInCurve>?>(null); private set
    var liveStatus by mutableStateOf<String?>(null); private set
    private var pendingLive: Preset? = null
    private var liveJob: Job? = null
    private var liveSent = 0
    val log = mutableStateListOf<String>()

    fun log(s: String) {
        Log.i(TAG, s)
        viewModelScope.launch(Dispatchers.Main) {
            log += s
            if (log.size > 300) log.removeRange(0, log.size - 300)
        }
    }

    private val codecWatch = CodecWatchStore(app)

    init {
        // keep what the background codec warning goes by current (CodecWatch.kt)
        viewModelScope.launch {
            snapshotFlow { status?.mode to slotChecks }.collect { (mode, checks) ->
                if (mode != null && mode != codecWatch.lastMode) { codecWatch.lastMode = mode; Remote.refreshTiles(getApplication()) }
                else if (mode != null) codecWatch.lastMode = mode
                for ((n, c) in checks) c.rates?.let { r ->
                    val name = favourites[n]?.takeIf { c.favouriteMatches == true }?.name ?: c.matches.firstOrNull()
                    codecWatch.setSlot(n, CodecWatchStore.SlotInfo(r, name, c.bands))
                }
            }
        }
    }

    fun start() {
        store.seedIfEmpty()
        reloadLibrary()
        btManager.adapter?.getProfileProxy(getApplication(), object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                a2dp = proxy as BluetoothA2dp
                refreshCodec()
            }
            override fun onServiceDisconnected(profile: Int) { a2dp = null }
        }, BluetoothProfile.A2DP)
    }

    fun reloadLibrary() {
        library = store.list()
        favourites = store.favourites()
    }

    fun earbudAddress(): String? = runCatching { findDevice().address }.getOrNull()

    fun selectedPreset(): Preset? = library.firstOrNull { it.name == selected }?.preset

    private fun findDevice(): BluetoothDevice {
        val bonded = btManager.adapter?.bondedDevices.orEmpty()
        val hits = bonded.filter { (it.name ?: "").contains("AZ100", ignoreCase = true) }
        return hits.firstOrNull() ?: throw IllegalStateException(
            "No paired device named *AZ100*. Paired: " + bonded.joinToString { it.name ?: it.address })
    }

    fun refreshCodec() {
        val dev = device ?: runCatching { findDevice() }.getOrNull() ?: return
        val proxy = a2dp ?: return
        // BluetoothA2dp.getCodecStatus is a system API: try it by reflection, and live without it if Android blocks it.
        val cfg = runCatching {
            val st = BluetoothA2dp::class.java.getMethod("getCodecStatus", BluetoothDevice::class.java).invoke(proxy, dev)
            st?.javaClass?.getMethod("getCodecConfig")?.invoke(st) as BluetoothCodecConfig?
        }.onFailure {
            val cause = (it as? java.lang.reflect.InvocationTargetException)?.targetException ?: it
            needsAssociation = cause is SecurityException && "CDM" in (cause.message ?: "")
            log("codec status not available: $cause")
        }.onSuccess { needsAssociation = false }.getOrNull()
        codec = cfg?.let {
            val name = when (it.codecType) {
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC -> "SBC"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC -> "AAC"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX -> "aptX"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD -> "aptX HD"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
                else -> "codec ${it.codecType}"
            }
            val rate = when (it.sampleRate) {
                BluetoothCodecConfig.SAMPLE_RATE_44100 -> 44100
                BluetoothCodecConfig.SAMPLE_RATE_48000 -> 48000
                BluetoothCodecConfig.SAMPLE_RATE_88200 -> 88200
                BluetoothCodecConfig.SAMPLE_RATE_96000 -> 96000
                else -> null
            }
            Codec(name, rate)
        }
        log("phone codec: ${codec ?: "unknown"}")
    }

    private fun op(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        viewModelScope.launch {
            try {
                mutex.withLock { withContext(Dispatchers.IO) { block() } }
            } catch (e: Exception) {
                log("$label failed: $e")
                message = "$label failed: ${e.message ?: e}"
                if (link?.closed == true) dropLink()
            } finally {
                busy = null
            }
        }
    }

    private fun dropLink() {
        link?.close(); link = null; earbuds = null
        conn = Conn.DISCONNECTED
    }

    fun connect() = op("Connect") {
        connError = null
        conn = Conn.CONNECTING
        try {
            val dev = findDevice()
            device = dev
            // After the app lost its link (process killed in the background), the first attempt can race the old
            // channel closing: retry once.
            val l = try { Link.open(dev, ::log) } catch (e: java.io.IOException) {
                log("connect failed ($e), retrying once"); Thread.sleep(1500); Link.open(dev, ::log)
            }
            link = l
            l.onIndication = ::onIndication
            l.onLost = { viewModelScope.launch { onLinkLost(l) } }
            earbuds = Earbuds(l, ::log)
            conn = Conn.CONNECTED
        } catch (e: Exception) {
            conn = Conn.DISCONNECTED
            connError = e.message ?: e.toString()
            log("connect failed: $e")
            return@op
        }
        readStatus()
        withContext(Dispatchers.Main) { refreshCodec() }
        firmwareCheck()
    }

    fun disconnect() = op("Disconnect") { dropLink() }

    /**
     * The control channel closed by itself: usually the Technics app's background service took it back (it does so
     * a few seconds after we connect while it runs). Show that now rather than failing on the next tap, and don't
     * reconnect by ourselves, which would only fight it.
     */
    private fun onLinkLost(l: Link) {
        if (link !== l) return
        log("control channel lost: another app (probably the Technics app) took it")
        dropLink()
        connError = "the channel was taken by another app, probably the Technics app"
    }

    /**
     * Changes the earbuds announce themselves (AirohaMmiMgr.checkNotifyFromDevice): noise control 0x000A after a
     * touch-control change (same payload as the get reply), and the sound mode 0x0901 for module 0
     * (module LE16, status, value).
     */
    private fun onIndication(m: Race.Msg) {
        val p = m.payload
        when {
            m.id == Race.GET_OUTSIDE_CTRL && p.size >= 4 -> {
                val mode = NoiseMode.of(p[1].toInt() and 0xFF) ?: return
                val nc = p[2].toInt() and 0xFF
                val amb = p[3].toInt() and 0xFF
                viewModelScope.launch(Dispatchers.Main) {
                    noise = noise?.copy(mode = mode, ncLevel = nc, ambientLevel = amb) ?: NoiseState(mode, nc, amb, null)
                    log("earbuds report noise control: ${mode.label}, NC $nc, ambient $amb")
                }
            }
            m.id == Race.GET_PARTNER && p.size >= 2 -> {
                val addr = p.copyOfRange(0, 2)
                viewModelScope.launch(Dispatchers.Main) {
                    val back = isPartner(addr)
                    if (back != bothBuds) log(if (back) "second earbud back" else "second earbud gone")
                    // at connect the news can beat the status read, which then holds the older answer
                    partnerNews = addr
                    status = status?.copy(partner = addr)
                    // the earbuds don't send the returning earbud's battery by themselves, so ask; a gone one greys out
                    if (back) askPartnerBattery() else battery = battery?.withRole(1, null)
                }
            }
            m.id == Race.TWS_GET_BATTERY && p.size >= 3 -> {
                // status, role (0 first earbud / 1 second), level. A non-zero status (06 while the second earbud is
                // away) means no reading: grey that ring rather than show 0 %.
                val role = p[1].toInt()
                if (role !in 0..1) return
                val level = (p[2].toInt() and 0xFF).takeIf { p[0].toInt() == 0 && it <= 100 }
                viewModelScope.launch(Dispatchers.Main) { battery = battery?.withRole(role, level) }
            }
            m.id == Race.GET_PEQ_GROUP && p.size >= 4 && p[0].toInt() == 0 && p[1].toInt() == 0 && p[2].toInt() == 0 -> {
                val mode = p[3].toInt() and 0xFF
                viewModelScope.launch(Dispatchers.Main) {
                    if (status?.mode != mode) log("earbuds report sound mode ${Race.MODES[mode] ?: "mode $mode"}")
                    status = status?.copy(mode = mode)
                }
            }
        }
    }

    /** Ask for the second earbud's battery a moment after it's back (it may not answer straight away), then once more. */
    private fun askPartnerBattery() {
        viewModelScope.launch(Dispatchers.IO) {
            for (wait in listOf(1500L, 4000L)) {
                delay(wait)
                val e = earbuds ?: return@launch
                runCatching { mutex.withLock { e.askBattery(partner = true) } }.onFailure { log("partner battery: $it") }
            }
        }
    }

    private fun readStatus() {
        partnerNews = null
        val st = earbuds!!.status().let { s -> partnerNews?.let { s.copy(partner = it) } ?: s }
        status = st
        noise = earbuds!!.readNoise()
        battery = earbuds!!.readBattery().also { log("battery: left ${it.left ?: "?"}%, right ${it.right ?: "?"}%, case ${it.case ?: "?"}%") }
        log("noise control: ${noise ?: "unknown"}")
        touch = runCatching { earbuds!!.readTouch() }.onFailure { log("touch setup: $it") }.getOrNull()
        log("touch: ${touch?.first} cycle ${touch?.second}")
        log("mode ${st.mode} (${Race.MODES[st.mode]}), partner ${st.partner.hex()}, fw ${st.fwAgent} / ${st.fwPartner}")
        st.slotsUi.forEach { (s, ui) -> log("custom $s sliders: ${ui?.enabledBands()?.joinToString { "%.0fHz %+.1f".format(it.freq, it.gain) } ?: "empty"}") }
    }

    fun refresh() = op("Read status") {
        readStatus()
        withContext(Dispatchers.Main) { refreshCodec() }
    }

    fun playSlot(slot: Int) = playMode(Race.CUSTOM_MODE.getValue(slot))

    /** Switch to sound mode [mode] (a custom slot or a built-in one) and check that it reads back. */
    fun playMode(mode: Int) = op("Switch to ${Race.MODES[mode] ?: "mode $mode"}") {
        val now = earbuds!!.setMode(mode)
        status = status?.copy(mode = now)
        if (now == mode) log("now playing ${Race.MODES[now]}")
        else {
            log("asked for mode $mode, earbuds report ${now ?: "nothing"}")
            message = "The earbuds didn't switch to ${Race.MODES[mode]} (mode reads back as ${now?.let { Race.MODES[it] ?: "mode $it" } ?: "?"})."
        }
    }

    /** The custom slot playing now (1–3), or null for a built-in mode / unknown. */
    fun playingSlot(): Int? = Race.CUSTOM_MODE.entries.firstOrNull { it.value == status?.mode }?.key

    /**
     * True when the phone streams at LDAC 96 / 88.2 kHz and custom [slot] (as last read back) has its own filters
     * for that rate with more than 9 bands, which the earbuds play too loud and swirling ([Rates.riskyHigh]).
     * False when it plays right, null when the codec or the slot isn't known.
     */
    fun slotUsesHighRate(slot: Int): Boolean? {
        val hz = codec?.rateHz ?: return null
        val c = slotChecks[slot] ?: return null
        val rates = c.rates ?: return null
        val bands = c.bands ?: return null
        val id = Rates.HZ.entries.firstOrNull { it.value == hz }?.key ?: return null
        return id in rates && Rates.riskyHigh(listOf(id), bands)
    }

    /** Which custom slot a live preview goes to: the one playing, else Custom 1. */
    fun previewSlot(): Int = Race.CUSTOM_MODE.entries.firstOrNull { it.value == status?.mode }?.key ?: 1

    fun preview(p: Preset) = op("Preview ${p.name}") {
        val slot = previewSlot()
        earbuds!!.preview(p, slot)
        status = status?.copy(mode = Race.CUSTOM_MODE.getValue(slot))
        log("previewing ${p.name} live in custom $slot (${Limits.previewBytes(p.encode())} bytes). Not stored.")
        message = "Playing ${p.name} live (not stored). Switching sound mode or reconnecting restores the saved EQ."
    }

    fun save(p: Preset, slot: Int) {
        if (!bothBuds) { message = ONE_BUD; return }
        op("Save ${p.name} to Custom $slot") {
            doSave(p, slot)
            // a favourite takes the preset's name, as a genre does (its icon stays; the old description no longer fits)
            if (slot != Genre.SLOT) setName(slot, SimplePrefs.Name(SimplePrefs.nameFor(p.name), ""))
        }
    }

    private fun doSave(p: Preset, slot: Int) {
        val writeUi = p.bands.size == Limits.APP_BANDS
        log("saving ${p.name} to custom $slot (largest message ${Limits.saveBytes(slot, p.encode())} bytes, sliders ${if (writeUi) "yes" else "no"})")
        earbuds!!.save(p, slot, writeUi) { log(it) }
        store.setFavourite(Favourite(slot, p.name, p.encode().hex(), p.toToml(), System.currentTimeMillis()))
        favourites = store.favourites()
        // keep the firmware-check snapshot current (not while an update report is pending: that needs the old one)
        if (fwChange == null) fwStore.snapshot?.let { snap ->
            val hex = p.encode().hex()
            fwStore.snapshot = snap.copy(slots = snap.slots + (slot to FirmwareStore.SlotSnap(hex, hex)), at = System.currentTimeMillis())
        }
        status = status?.copy(mode = Race.CUSTOM_MODE.getValue(slot))
        if (slot == Genre.SLOT) genreSlotSaved(p)
        readAllSlots() // keeps the slot list (and its sample rates) current
        message = "Saved ${p.name} to Custom $slot on both earbuds."
    }

    /** Read each built-in mode's coefficient NVKey (found via the group table) and decode it into bands. Read-only. */
    fun readBuiltIns() = op("Read built-in modes") {
        val e = earbuds!!
        val table = BuiltIn.groupTable(e.readNvKey(BuiltIn.GROUP_TABLE) ?: throw StepFailed("the earbuds sent no PEQ group table"))
        val fw = status?.fwAgent?.let { ", firmware $it" } ?: ""
        val out = LinkedHashMap<Int, BuiltInCurve>()
        for (mode in Race.BUILT_IN) {
            val label = Race.MODES.getValue(mode)
            val key = BuiltIn.modeKey(table, mode)
            val d = key?.let { k ->
                e.readNvKey(k)?.let { blob ->
                    runCatching { BuiltIn.decode(blob, builtInBase(mode),
                        "Copy of the Technics $label sound mode (NVKey %04X%s), read from the earbuds".format(k, fw)) }
                        .onFailure { log("decoding $label: $it") }.getOrNull()
                }
            }
            out[mode] = BuiltInCurve(mode, key, d)
            log("built-in $label: " + when {
                key == null -> "no EQ"
                d == null -> "NVKey %04X: couldn't decode".format(key)
                else -> "NVKey %04X, %d bands, master %s dB%s".format(key, d.preset.bands.size, d.preset.masterDb,
                    if (d.exact) " (exact)" else " (approximate)")
            })
        }
        builtIns = out
    }

    /** File-name base for a copy of built-in [mode], e.g. technics_bass_plus. */
    fun builtInBase(mode: Int) = "technics_" + Race.MODES.getValue(mode).lowercase().replace("+", "_plus").replace(" ", "_")

    /** Debug: log the raw PEQ NVKeys (audio path 0xE401, group table 0xE402.., coefficients 0xE410..). Read-only. */
    fun dumpPeqKeys() = op("Read PEQ tables") {
        val link = earbuds!!
        for (key in 0xE401..0xE42F) {
            val r = runCatching { link.readNvKeyRaw(key) }
            r.onSuccess { p -> log("nvkey %04X: %d bytes: %s".format(key, p.size, p.hex())) }
                .onFailure { log("nvkey %04X: %s".format(key, it.message)) }
        }
    }

    /** Read each slot's coefficients back from both earbuds and match them against the library. */
    fun checkSlots() = op("Read slots back") {
        val reads = readAllSlots()
        if (fwChange == null) takeSnapshot(reads)
    }

    /** Both earbuds' coefficient data for Custom 1–3 (hex; null where unreadable). Also fills [slotChecks]. */
    private fun readAllSlots(): Map<Int, FirmwareStore.SlotSnap> {
        val out = HashMap<Int, SlotCheck>()
        val snaps = HashMap<Int, FirmwareStore.SlotSnap>()
        val byBlob = library.mapNotNull { e -> e.preset?.let { p -> runCatching { p.encode().hex() }.getOrNull()?.let { it to e.name } } }
        val dst = earbuds!!.partner()
        // a fresh answer: keep the save buttons in step with it
        if (isPartner(dst) != bothBuds) {
            log(if (isPartner(dst)) "second earbud found" else "second earbud not found")
            status = status?.copy(partner = dst)
        }
        for (slot in 1..3) {
            val data = earbuds!!.readSlotCoef(slot)
            val partnerData = if (isPartner(dst)) earbuds!!.readPartnerSlotCoef(dst, slot) else null
            snaps[slot] = FirmwareStore.SlotSnap(data?.hex(), partnerData?.hex())
            val partnerSame = partnerData?.let { data != null && it.contentEquals(data) }
            val hex = data?.hex()
            val matches = byBlob.filter { it.first == hex }.map { it.second }
            val fav = favourites[slot]?.let { it.blobHex == hex }
            val blocks = data?.let { runCatching { Coef.splitBlocks(it) }.getOrNull() }
            val rates = blocks?.keys?.toList()
            val bands = blocks?.values?.firstOrNull()?.firstOrNull()?.toInt()
            out[slot] = SlotCheck(data?.size ?: 0, matches, fav, partnerSame, rates, bands)
            log("custom $slot coefficients: ${data?.size ?: 0} bytes, matches ${matches.ifEmpty { listOf("no library preset") }}" +
                (fav?.let { ", app's record ${if (it) "matches" else "DIFFERS"}" } ?: "") +
                ", second earbud ${when (partnerSame) { null -> "no answer"; true -> "same"; false -> "DIFFERENT" }}")
        }
        slotChecks = out
        return snaps
    }

    // --- firmware watch ----------------------------------------------------------------

    val fwStore = FirmwareStore(app)
    var knownFw by mutableStateOf(fwStore.known); private set
    var lastNotice by mutableStateOf(fwStore.lastNotice); private set
    /** (version before, version now) when the earbuds' firmware changed since the last snapshot. */
    var fwChange by mutableStateOf<Pair<String, String>?>(null); private set
    var slotReports by mutableStateOf<List<Firmware.SlotReport>>(emptyList()); private set

    /** Whether the user has given this app notification access (for the Technics notices). */
    var watchEnabled by mutableStateOf(false); private set

    fun reloadFirmwareState() {
        knownFw = fwStore.known; lastNotice = fwStore.lastNotice
        watchEnabled = androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(getApplication())
            .contains(getApplication<Application>().packageName)
    }

    private fun currentVersion() = status?.let { Firmware.versionKey(it.fwAgent, it.fwPartner) }

    private fun takeSnapshot(reads: Map<Int, FirmwareStore.SlotSnap>) {
        val ver = currentVersion() ?: return
        fwStore.snapshot = FirmwareStore.Snapshot(ver, System.currentTimeMillis(), reads)
    }

    /** Coefficient hex → name of a preset with exactly those bytes (library first, then this app's save records). */
    private fun knownBlobs(): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        favourites.values.forEach { m[it.blobHex] = it.name }
        library.forEach { e -> e.preset?.let { p -> runCatching { p.encode().hex() }.getOrNull()?.let { m[it] = e.name } } }
        return m
    }

    private fun presetForBlob(hex: String): Preset? =
        library.firstOrNull { e -> e.preset?.let { runCatching { it.encode().hex() }.getOrNull() } == hex }?.preset
            ?: favourites.values.firstOrNull { it.blobHex == hex }?.let { runCatching { Preset.parse(it.name, it.toml) }.getOrNull() }

    /**
     * On every connect: read the firmware version and all slots. Same version → refresh the snapshot.
     * Changed → compare the slots with the snapshot taken under the old firmware and keep that snapshot until the
     * user has dealt with it.
     */
    private fun firmwareCheck() {
        val ver = currentVersion() ?: run { log("firmware version unknown: no firmware check"); return }
        val reads = readAllSlots()
        val known = fwStore.known
        when {
            known == null -> {
                fwStore.known = FirmwareStore.Known(ver, System.currentTimeMillis())
                takeSnapshot(reads)
                log("firmware $ver noted; slot snapshot taken")
            }
            known.version == ver -> if (fwChange == null) takeSnapshot(reads)
            else -> {
                fwChange = known.version to ver
                val snap = fwStore.snapshot
                slotReports = (1..3).map {
                    Firmware.compare(it, snap?.slots?.get(it)?.agent, reads[it]?.agent, reads[it]?.partner, knownBlobs())
                }
                log("FIRMWARE CHANGED ${known.version} -> $ver; slots: " + slotReports.joinToString { "${it.slot} ${it.state}" })
            }
        }
        reloadFirmwareState()
    }

    /** Put back what a slot held before the update (a preset with exactly the old bytes), then compare again. */
    fun resaveAfterUpdate(r: Firmware.SlotReport) = op("Re-save Custom ${r.slot}") {
        val hex = fwStore.snapshot?.slots?.get(r.slot)?.agent ?: throw IllegalStateException("no snapshot for Custom ${r.slot}")
        val p = presetForBlob(hex) ?: throw IllegalStateException("no preset with the old Custom ${r.slot} data")
        doSave(p, r.slot)
        val reads = readAllSlots()
        val snap = fwStore.snapshot
        slotReports = slotReports.map {
            if (it.slot != r.slot) it
            else Firmware.compare(it.slot, snap?.slots?.get(it.slot)?.agent, reads[it.slot]?.agent, reads[it.slot]?.partner, knownBlobs())
        }
    }

    /** The user has seen the post-update report: remember the new version and take a fresh snapshot. */
    fun acknowledgeFirmware() = op("Remember new firmware") {
        val ver = currentVersion() ?: return@op
        fwStore.known = FirmwareStore.Known(ver, System.currentTimeMillis())
        fwChange = null
        slotReports = emptyList()
        takeSnapshot(readAllSlots())
        reloadFirmwareState()
        log("firmware $ver remembered; new slot snapshot taken")
    }

    /** The Technics app needs the control channel: let it go before opening it. */
    fun releaseForTechnics() { if (conn == Conn.CONNECTED) disconnect() }

    // --- live editing -------------------------------------------------------------------

    /**
     * Send [p] live to the earbuds. Calls are coalesced: while one preview is in flight only the newest edit
     * waits, so dragging a slider never queues up messages.
     */
    fun queueLive(p: Preset) {
        val e = earbuds ?: run { liveStatus = "Not connected"; return }
        pendingLive = p
        if (liveJob?.isActive == true) return
        liveJob = viewModelScope.launch {
            delay(120)
            while (true) {
                val next = pendingLive ?: break
                pendingLive = null
                val blob = try { next.encode() } catch (ex: Exception) { liveStatus = "Not sent: ${ex.message}"; continue }
                if (Limits.previewBytes(blob) > Limits.MAX_MSG) { liveStatus = "Not sent: message too big"; continue }
                try {
                    val first = liveSlot == null
                    val slot = liveSlot ?: previewSlot()
                    mutex.withLock { withContext(Dispatchers.IO) { e.previewBlob(blob, slot, checkMode = first) } }
                    if (first) { liveSlot = slot; status = status?.copy(mode = Race.CUSTOM_MODE.getValue(slot)) }
                    liveSent++
                    liveStatus = "Live in Custom $slot (${Limits.previewBytes(blob)} bytes, update $liveSent)"
                } catch (ex: Exception) {
                    log("live preview failed: $ex")
                    liveStatus = "Live preview failed: ${ex.message}"
                    if (link?.closed == true) dropLink()
                    break
                }
            }
        }
    }

    /** Stop live editing and put the slot's stored EQ back (read back from the earbud and sent again, no mode switch). */
    fun endLive() {
        val slot = liveSlot ?: return
        pendingLive = null
        liveSlot = null
        liveSent = 0
        liveStatus = null
        val job = liveJob
        viewModelScope.launch {
            job?.join() // outside the lock: the live job needs it to finish
            restoreSlot(slot)
        }
    }

    private fun restoreSlot(slot: Int) = op("Restore Custom $slot") {
        val e = earbuds ?: return@op
        val stored = e.readSlotCoef(slot) ?: throw IllegalStateException("Custom $slot reads back empty")
        e.previewBlob(stored, slot, checkMode = false)
        log("custom $slot: stored EQ restored (${stored.size} bytes)")
        message = "Custom $slot is back to its stored EQ."
    }

    /** Write [p] to the library as <name>.toml; returns the file's preset name. */
    fun saveToLibrary(p: Preset): String {
        val f = store.write(p.name, p.toToml())
        reloadLibrary()
        selected = f.nameWithoutExtension
        log("saved ${f.name} to the library")
        return f.nameWithoutExtension
    }

    fun libraryHas(name: String) = library.any { it.name == name }

    /** A library preset whose encoded filters are byte-for-byte those of [p], if any. */
    fun libraryMatch(p: Preset): String? {
        val blob = runCatching { p.encode() }.getOrNull() ?: return null
        return library.firstOrNull { e -> e.preset?.let { runCatching { it.encode() }.getOrNull() }?.contentEquals(blob) == true }?.name
    }

    /** [base], or base_2, base_3… if the library already has it. */
    fun freeName(base: String): String {
        var n = base; var k = 2
        while (libraryHas(n)) n = "${base}_${k++}"
        return n
    }

    fun deleteFromLibrary(name: String) {
        library.firstOrNull { it.name == name }?.file?.delete()
        if (selected == name) selected = null
        reloadLibrary()
        message = "Deleted $name"
    }

    /** An import waiting for the user's OK (from the file picker, the share sheet or "open with"). */
    data class PendingImport(val name: String, val text: String, val preset: Preset, val clash: Boolean)
    var pendingImport by mutableStateOf<PendingImport?>(null)

    /** Check [text] and ask before adding it: [name] is the file name it came with. */
    fun offerImport(name: String, raw: String, source: String) {
        val base = PresetStore.safeName(name.removeSuffix(".txt"))
        var text = if (raw.endsWith("\n")) raw else raw + "\n" // text shares often drop the last newline
        val apo = Apo.looksLike(text)
        val preset = try { if (apo) Apo.parse(base, text) else Preset.parse(base, text) } catch (e: Exception) {
            log("import from $source refused: ${e.message}")
            val what = if (name == "shared") "that" else name
            message = if (apo) "Can't import $what: ${e.message}" else "Can't import $what: not an AZ100 EQ preset (${e.message})"; return
        }
        if (apo) text = preset.toToml() // the library keeps TOML
        val existing = library.firstOrNull { it.name == base }
        if (existing != null && existing.file.readText() == text) {
            log("import from $source: $base is already in the library (same file)")
            selected = base; message = "$base is already in the library (same file)."; return
        }
        log("import offered from $source: $base (${preset.bands.size} bands)")
        pendingImport = PendingImport(base, text, preset, clash = existing != null)
    }

    /** Store the pending import, as its own name ([keepBoth] false: replacing a clash) or under a free name. */
    fun confirmImport(keepBoth: Boolean) {
        val p = pendingImport ?: return
        pendingImport = null
        var name = p.name
        if (keepBoth) { var k = 2; while (libraryHas(name)) name = "${p.name}_${k++}" }
        val f = store.write(name, p.text)
        reloadLibrary()
        selected = f.nameWithoutExtension
        log("imported ${f.name}" + if (p.clash && !keepBoth) " (replaced the old one)" else "")
        message = "Imported ${f.name}"
    }

    init {
        // the Quick Settings tiles show the last noise control seen, and act through this link while it is open
        viewModelScope.launch {
            snapshotFlow { noise?.mode }.collect { m ->
                if (m != null && m != Remote.lastNoise(getApplication())) {
                    Remote.saveNoise(getApplication(), m); Remote.refreshTiles(getApplication())
                }
            }
        }
        Remote.app = ::remote
    }

    /** A tile tap while the app holds the link: run it here, so the two never fight over the control channel. */
    private fun remote(action: Remote.Action, done: (Remote.Outcome) -> Unit): Boolean {
        if (conn != Conn.CONNECTED || busy != null) return false
        when (action) {
            Remote.Action.NEXT_FAVOURITE -> op("Next favourite (tile)") {
                try {
                    val want = Remote.nextFavourite(status?.mode)
                    val now = earbuds!!.setMode(want)
                    status = status?.copy(mode = now)
                    log("tile: now playing ${Race.MODES[now] ?: now}")
                    done(Remote.Outcome(now == want, Remote.favouriteLabel(getApplication(), now)))
                } catch (e: Exception) { done(Remote.Outcome(false, "Earbuds didn't answer")); throw e }
            }
            Remote.Action.NEXT_NOISE -> op("Next noise control (tile)") {
                try {
                    val n = noise ?: earbuds!!.readNoise()
                    if (n == null) { done(Remote.Outcome(false, "Earbuds didn't answer")); return@op }
                    val next = Remote.nextNoise(n.mode)
                    earbuds!!.setNoise(next, n.ncLevel, n.ambientLevel)
                    noise = n.copy(mode = next)
                    log("tile: noise control now ${next.label}")
                    done(Remote.Outcome(true, next.label))
                } catch (e: Exception) { done(Remote.Outcome(false, "Earbuds didn't answer")); throw e }
            }
        }
        return true
    }

    override fun onCleared() {
        if (Remote.app == ::remote) Remote.app = null
        link?.close()
        a2dp?.let { btManager.adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
    }
}
