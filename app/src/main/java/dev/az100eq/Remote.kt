package dev.az100eq

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import dev.az100eq.bt.Earbuds
import dev.az100eq.bt.Link
import dev.az100eq.core.Genre
import dev.az100eq.core.NoiseMode
import dev.az100eq.core.Race
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Quick actions for the Quick Settings tiles. They go through the app's own link when it is connected (so the two
 * never fight over the control channel), else through a short link of their own. Like the app, they can't reach the
 * earbuds while the Technics app holds the channel.
 */
object Remote {
    enum class Action { NEXT_FAVOURITE, NEXT_NOISE }
    data class Outcome(val ok: Boolean, val text: String)

    /** Set by the app's view model while it lives. Returns false when it can't take the action (not connected or busy). */
    @Volatile var app: ((Action, (Outcome) -> Unit) -> Boolean)? = null

    /** Custom 1 → 2 → 1; from a built-in mode or a genre (Custom 3, Genre.SLOT), Custom 1. Genres are picked on Home. */
    fun nextFavourite(mode: Int?): Int {
        val order = (1 until Genre.SLOT).map { Race.CUSTOM_MODE.getValue(it) }
        val i = order.indexOf(mode)
        return order[(i + 1) % order.size]
    }

    /** Noise cancelling → Ambient → Off → Noise cancelling. */
    fun nextNoise(m: NoiseMode?) = when (m) {
        NoiseMode.NOISE_CANCELLING -> NoiseMode.AMBIENT
        NoiseMode.AMBIENT -> NoiseMode.OFF
        else -> NoiseMode.NOISE_CANCELLING
    }

    fun favouriteLabel(ctx: Context, mode: Int?): String {
        val slot = Race.CUSTOM_MODE.entries.firstOrNull { it.value == mode }?.key
        val prefs = SimplePrefs(ctx)
        // a genre in Genre.SLOT carries its name (set when it's stored there)
        slot?.let { prefs.name(it) }?.let { return it.name }
        return slot?.let { s -> "Custom $s" + (CodecWatchStore(ctx).slot(s)?.name?.let { " · $it" } ?: "") }
            ?: mode?.let { Race.MODES[it] } ?: "Unknown"
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("tiles", Context.MODE_PRIVATE)
    fun lastNoise(ctx: Context): NoiseMode? = NoiseMode.of(prefs(ctx).getInt("noise", -1))
    fun saveNoise(ctx: Context, m: NoiseMode?) { prefs(ctx).edit().putInt("noise", m?.code ?: -1).apply() }

    /** Ask both tiles to redraw (after the app changed the sound mode or noise control). */
    fun refreshTiles(ctx: Context) {
        for (c in listOf(FavouriteTile::class.java, NoiseTile::class.java))
            runCatching { TileService.requestListeningState(ctx, ComponentName(ctx, c)) }
    }

    /** Blocking: open a link of our own, do [action], close. */
    @SuppressLint("MissingPermission")
    fun runStandalone(ctx: Context, action: Action): Outcome {
        val log: (String) -> Unit = { Log.i(TAG, "tile: $it") }
        val dev = ctx.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty()
            .firstOrNull { (it.name ?: "").contains("AZ100", ignoreCase = true) } ?: return Outcome(false, "Earbuds not paired")
        val link = try { Link.open(dev, log) } catch (e: Exception) {
            log("couldn't open the control channel: $e")
            return Outcome(false, "Can't reach the earbuds (Technics app open?)")
        }
        return link.use { l ->
            try {
                val e = Earbuds(l, log)
                when (action) {
                    Action.NEXT_FAVOURITE -> {
                        val want = nextFavourite(e.readMode())
                        val got = e.setMode(want)
                        if (got != null) CodecWatchStore(ctx).lastMode = got
                        log("now playing ${Race.MODES[got] ?: got}")
                        Outcome(got == want, favouriteLabel(ctx, got))
                    }
                    Action.NEXT_NOISE -> {
                        val n = e.readNoise() ?: return@use Outcome(false, "Earbuds didn't answer")
                        val next = nextNoise(n.mode)
                        e.setNoise(next, n.ncLevel, n.ambientLevel)
                        saveNoise(ctx, next)
                        log("noise control now ${next.label}")
                        Outcome(true, next.label)
                    }
                }
            } catch (e: IOException) {
                log("failed: $e"); Outcome(false, "Earbuds didn't answer")
            }
        }
    }
}

/** A tile that runs one [Remote.Action] per tap and shows the last known state. */
abstract class RemoteTile(private val action: Remote.Action) : TileService() {
    @Volatile private var lastError: String? = null

    override fun onStartListening() = draw()

    override fun onClick() {
        val t = qsTile ?: return
        t.state = Tile.STATE_UNAVAILABLE
        t.subtitle = "Switching…"
        t.updateTile()
        val done: (Remote.Outcome) -> Unit = { o ->
            Handler(Looper.getMainLooper()).post { lastError = o.text.takeIf { !o.ok }; draw() }
        }
        if (Remote.app?.invoke(action, done) == true) return
        thread(name = "tile") { done(Remote.runStandalone(applicationContext, action)) }
    }

    private fun draw() {
        val t = qsTile ?: return
        render(t)
        lastError?.let { t.subtitle = it }
        t.updateTile()
    }

    abstract fun render(t: Tile)
}

/** Steps through the two favourites (Custom 1 and 2); Custom 3 holds the genre picked on Home. */
class FavouriteTile : RemoteTile(Remote.Action.NEXT_FAVOURITE) {
    override fun render(t: Tile) {
        val mode = CodecWatchStore(this).lastMode
        val custom = mode in Race.CUSTOM_MODE.values
        t.label = "EQ favourite"
        t.subtitle = Remote.favouriteLabel(this, mode)
        t.state = if (custom) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    }
}

/** Steps through noise cancelling, ambient and off. */
class NoiseTile : RemoteTile(Remote.Action.NEXT_NOISE) {
    override fun render(t: Tile) {
        val m = Remote.lastNoise(this)
        t.label = "Noise control"
        t.subtitle = m?.label ?: "Tap to switch"
        t.state = if (m == null || m == NoiseMode.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
    }
}
