package dev.az100eq

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import dev.az100eq.core.Race
import dev.az100eq.core.Rates

/**
 * What the background codec warning needs, saved whenever the app sees it: the sound mode the earbuds were last
 * on and which sample rates each custom slot has filters for. The receiver can't ask the earbuds (that would take
 * the control channel from the Technics app), so it goes by what AZ100 EQ saw last.
 */
class CodecWatchStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("codecwatch", Context.MODE_PRIVATE)

    data class SlotInfo(val rates: List<Int>, val name: String?, val bands: Int? = null)

    var lastMode: Int?
        get() = prefs.getInt("mode", -1).takeIf { it >= 0 }
        set(v) { prefs.edit().putInt("mode", v ?: -1).apply() }

    fun slot(n: Int): SlotInfo? = prefs.getString("rates$n", null)?.let { r ->
        SlotInfo(r.split(',').filter { it.isNotBlank() }.map { it.toInt() }, prefs.getString("name$n", null),
            prefs.getInt("bands$n", -1).takeIf { it >= 0 })
    }

    fun setSlot(n: Int, info: SlotInfo) {
        prefs.edit().putString("rates$n", info.rates.joinToString(",")).putString("name$n", info.name)
            .putInt("bands$n", info.bands ?: -1).apply()
    }
}

/** Debug builds can fake a codec with `adb shell am broadcast -a dev.az100eq.TEST_CODEC --ei hz 96000 -n dev.az100eq/.CodecReceiver`. */
class CodecReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(ctx: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            ACTION_CODEC_CONFIG_CHANGED -> {
                val dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (dev != null && !isEarbuds(dev)) return
                val st = intent.getParcelableExtra(BluetoothCodecStatus.EXTRA_CODEC_STATUS, BluetoothCodecStatus::class.java)
                val cfg = st?.codecConfig
                Log.i(TAG, "background codec broadcast: ${cfg?.let { "type ${it.codecType}, rate ${it.sampleRate}" } ?: "no codec status"}")
                check(ctx, cfg?.let { codecName(it.codecType) }, cfg?.let { rateHz(it.sampleRate) })
            }
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                val dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                if (dev != null && isEarbuds(dev) && state == BluetoothProfile.STATE_DISCONNECTED) {
                    Log.i(TAG, "background: earbuds' audio disconnected, codec warning cleared")
                    cancel(ctx)
                }
            }
            ACTION_TEST -> if (BuildConfig.DEBUG) check(ctx, "test", intent.getIntExtra("hz", 0).takeIf { it > 0 })
        }
    }

    @SuppressLint("MissingPermission")
    private fun isEarbuds(d: BluetoothDevice) = runCatching { (d.name ?: "").contains("AZ100", ignoreCase = true) }.getOrDefault(true)

    companion object {
        const val ACTION_CODEC_CONFIG_CHANGED = "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED" // BluetoothA2dp, hidden
        const val ACTION_TEST = "dev.az100eq.TEST_CODEC"
        private const val CHANNEL = "codec"
        private const val NOTIFICATION_ID = 2

        /** True while MainActivity is on screen: it shows the same warning itself. */
        @Volatile var appVisible = false

        fun codecName(type: Int) = when (type) {
            BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC -> "SBC"
            BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC -> "AAC"
            BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX -> "aptX"
            BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD -> "aptX HD"
            BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
            else -> "codec $type"
        }

        fun rateHz(bits: Int) = when (bits) {
            BluetoothCodecConfig.SAMPLE_RATE_44100 -> 44100
            BluetoothCodecConfig.SAMPLE_RATE_48000 -> 48000
            BluetoothCodecConfig.SAMPLE_RATE_88200 -> 88200
            BluetoothCodecConfig.SAMPLE_RATE_96000 -> 96000
            else -> null
        }

        private fun slotLabel(n: Int, info: CodecWatchStore.SlotInfo?) = "Custom $n" + (info?.name?.let { " ($it)" } ?: "")

        /**
         * The warning for [codec] at [hz] given the last mode seen: when the phone streams LDAC 96 / 88.2 kHz and the
         * playing custom slot has its own filters for that rate with more than 9 bands, which the earbuds play too
         * loud and swirling ([Rates.riskyHigh]). Null otherwise, also when the band count isn't known yet.
         */
        fun warning(store: CodecWatchStore, codec: String?, hz: Int?): Pair<String, String>? {
            val rid = Rates.HZ.entries.firstOrNull { it.value == hz }?.key ?: return null
            if (rid !in Rates.HIGH) return null
            val slot = Race.CUSTOM_MODE.entries.firstOrNull { it.value == store.lastMode }?.key ?: return null
            val info = store.slot(slot) ?: return null
            val bands = info.bands ?: return null
            if (rid !in info.rates || !Rates.riskyHigh(listOf(rid), bands)) return null
            val khz = "%.1f".format(hz!! / 1000.0).removeSuffix(".0")
            val others = (1..3).filter { n ->
                n != slot && store.slot(n)?.let { s -> rid !in s.rates || s.bands?.let { !Rates.riskyHigh(listOf(rid), it) } == true } == true
            }
            val title = "${slotLabel(slot, info)} has $bands-band $khz kHz filters"
            val text = "The phone now streams ${codec ?: "audio"} at $khz kHz, and the earbuds play $khz kHz filters with " +
                "more than ${Rates.HIGH_SAFE_BANDS} bands too loud, " +
                "with a swirling sound. " +
                (if (others.isEmpty()) "Open AZ100 EQ to make a 48 + 44.1 kHz version, or switch the phone to AAC."
                else "Switch to " + others.joinToString(" or ") { slotLabel(it, store.slot(it)) } + ", or open AZ100 EQ.") +
                " (Based on the sound mode AZ100 EQ last saw.)"
            return title to text
        }

        fun check(ctx: Context, codec: String?, hz: Int?) {
            val w = warning(CodecWatchStore(ctx), codec, hz)
            if (w == null) { Log.i(TAG, "background codec check: ${codec ?: "?"} ${hz ?: "?"} Hz is fine for the last mode seen"); cancel(ctx); return }
            if (appVisible) { Log.i(TAG, "background codec check: ${w.first} (app open, no notification)"); return }
            if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                Log.i(TAG, "codec warning not shown: no notification permission"); return
            }
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Codec warnings", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When the phone streams LDAC 96 kHz and the playing custom slot has 96 kHz filters with too many bands"
            })
            val open = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(NOTIFICATION_ID, Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(w.first).setContentText(w.second)
                .setStyle(Notification.BigTextStyle().bigText(w.second))
                .setOnlyAlertOnce(true)
                .setContentIntent(open).setAutoCancel(true).build())
            Log.i(TAG, "background codec warning: ${w.first}")
        }

        fun cancel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }
}
