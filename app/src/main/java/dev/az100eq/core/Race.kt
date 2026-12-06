package dev.az100eq.core

import java.io.ByteArrayOutputStream

/** Airoha RACE framing and the EQ message sequences of Technics Audio Connect (port of tools/race.py). */
object Race {
    const val CMD = 0x5A
    const val RESP = 0x5B
    const val IND = 0x5D

    const val READ_NVKEY = 0x0A00
    const val WRITE_NVKEY = 0x0A01
    const val RECLAIM_NVKEY = 0x0A03
    const val SAVE_STATUS = 0x09FD
    const val SET_PEQ_GROUP = 0x0900
    const val GET_PEQ_GROUP = 0x0901
    const val REALTIME_PEQ = 0x0E03
    const val GET_PARTNER = 0x0D00
    const val RELAY = 0x0D01
    /** MmiStageGetFwVersion (libmmi): payload [0 = agent, 1 = partner]; answered by an indication. */
    const val GET_FW_VERSION = 0x1C07
    /** Which earbud the phone talks to (MmiStageCheckAgentChannel): reply status, 1 = right. */
    const val CHECK_AGENT_CHANNEL = 0x0CD4
    /** Earbud battery (MmiStageTwsGetBattery): payload [0 agent | 1 partner]; reply 5B status, then 5D [status, role, level]. Also pushed unasked. */
    const val TWS_GET_BATTERY = 0x0CD6
    /** Charging case battery (StageGetCradleBattery, Panasonic customer id): reply status, level. */
    const val GET_CRADLE_BATTERY = 0x0040
    /**
     * Panasonic customer commands (RaceIdPana) used by the Technics app's noise-control screen
     * (OutsideControlFragmentZui). Outside control = Off / noise cancelling / ambient plus both levels (1–100);
     * reply payload: status, mode, NC level, ambient level. The app never sends FIX_OUTSIDECTRL (0x0030) for the AZ100.
     */
    const val GET_OUTSIDE_CTRL = 0x000A
    const val SET_OUTSIDE_CTRL = 0x000B
    const val GET_ADAPTIVE_ANC = 0x0067
    const val SET_ADAPTIVE_ANC = 0x0068
    /** Which modes the noise-control touch gesture cycles through: reply status, bits (1 off, 2 NC, 4 ambient). */
    const val GET_OUTSIDE_TOGGLE = 0x0015
    /**
     * Touch-sensor button map of one earbud: payload [0 left / 1 right, 0]; the data comes as an indication:
     * status, earbud, ?, then music / incoming call / talking, each [single, double, triple tap, long press].
     */
    const val GET_KEYMAP = 0x0019
    /** Ambient type (AmbientModeFragmentZui): reply status, type, music mode; set [type, music mode]. */
    const val GET_AMBIENT_MODE = 0x0021
    const val SET_AMBIENT_MODE = 0x0022

    /**
     * Sound modes (SET_PEQ_GROUP / GET_PEQ_GROUP byte), named as the Technics app labels them for the AZ100
     * (DeviceMmiConstants SOUNDE_MODE_*, row_sound_mode.xml). Mode 0 is "DIRECT" on the AZ100 ("OFF" on older
     * models); 4 and 5 are BASS_ENHANCER2 / CLEAR_VOICE2 internally but labelled TREBLE+ / DYNAMIC.
     */
    val MODES = mapOf(0 to "Direct", 1 to "Bass+", 2 to "Vocal", 3 to "Custom 1", 4 to "Treble+",
        5 to "Dynamic", 9 to "Super Bass+", 10 to "Custom 2", 11 to "Custom 3")
    /** Built-in modes in the Technics app's order. Selected only, never written to. */
    val BUILT_IN = listOf(0, 1, 9, 2, 4, 5)
    val CUSTOM_MODE = mapOf(1 to 3, 2 to 10, 3 to 11)

    fun coefNvKey(slot: Int) = 58411 + slot // MgrPeqData.setPeqCoefTargetNvKey
    fun uiNvKey(slot: Int) = 61183 + slot   // MgrPeqData.setPeqUiDataNvKey

    fun frame(type: Int, id: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x05); out.write(type); out.u16(payload.size + 2); out.u16(id); out.write(payload)
        return out.toByteArray()
    }

    fun cmd(id: Int, payload: ByteArray = ByteArray(0)) = frame(CMD, id, payload)
    /** Wrap a whole RACE frame for the partner earbud; dst = the 2 bytes GET_PARTNER returned (05 06). */
    fun relay(dst: ByteArray, inner: ByteArray) = cmd(RELAY, dst + inner)

    private fun le16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte())

    fun readNvKey(key: Int, maxLen: Int = 1000) = cmd(READ_NVKEY, le16(key) + le16(maxLen))
    fun writeNvKey(key: Int, data: ByteArray) = cmd(WRITE_NVKEY, le16(key) + data)
    fun reclaim(size: Int) = cmd(RECLAIM_NVKEY, le16(size))
    fun saveStatus(key: Int) = cmd(SAVE_STATUS, byteArrayOf(0) + le16(key))
    fun setMode(mode: Int) = cmd(SET_PEQ_GROUP, le16(0) + byteArrayOf(mode.toByte()))
    fun getMode() = cmd(GET_PEQ_GROUP, le16(0))
    fun getPartner() = cmd(GET_PARTNER)
    fun realtime(coef: ByteArray, phase: Int = 0) = cmd(REALTIME_PEQ, byteArrayOf(phase.toByte()) + coef)
    fun getFwVersion(partner: Boolean) = cmd(GET_FW_VERSION, byteArrayOf(if (partner) 1 else 0))
    fun checkAgentChannel() = cmd(CHECK_AGENT_CHANNEL)
    fun getBattery(partner: Boolean) = cmd(TWS_GET_BATTERY, byteArrayOf(if (partner) 1 else 0))
    fun getCradleBattery() = cmd(GET_CRADLE_BATTERY)
    fun getOutsideCtrl() = cmd(GET_OUTSIDE_CTRL)
    fun setOutsideCtrl(mode: NoiseMode, ncLevel: Int, ambientLevel: Int) =
        cmd(SET_OUTSIDE_CTRL, byteArrayOf(mode.code.toByte(), ncLevel.coerceIn(1, 100).toByte(), ambientLevel.coerceIn(1, 100).toByte()))
    fun getAdaptiveAnc() = cmd(GET_ADAPTIVE_ANC)
    fun setAdaptiveAnc(on: Boolean) = cmd(SET_ADAPTIVE_ANC, byteArrayOf(if (on) 1 else 0))
    fun getOutsideToggle() = cmd(GET_OUTSIDE_TOGGLE)
    fun getKeymap(right: Boolean) = cmd(GET_KEYMAP, byteArrayOf(if (right) 1 else 0, 0))
    fun getAmbientMode() = cmd(GET_AMBIENT_MODE)
    fun setAmbientMode(type: AmbientType) = cmd(SET_AMBIENT_MODE, byteArrayOf(type.code.toByte(), type.music.toByte()))

    fun saveCoefSteps(slot: Int, coef: ByteArray): List<ByteArray> {
        val key = coefNvKey(slot)
        return listOf(reclaim(coef.size), writeNvKey(key, coef), saveStatus(key))
    }

    fun saveUiSteps(slot: Int, ui: ByteArray) = listOf(reclaim(ui.size), writeNvKey(uiNvKey(slot), ui))

    data class Msg(val type: Int, val id: Int, val payload: ByteArray) {
        override fun toString() = "%02x %04x %s".format(type, id, payload.hex())
    }

    fun parseOne(data: ByteArray): Msg {
        val msgs = Parser().feed(data)
        require(msgs.size == 1) { "expected one RACE frame, got ${msgs.size}" }
        return msgs[0]
    }

    /** Incremental parser: feed raw RFCOMM bytes, get whole messages. */
    class Parser {
        private var buf = ByteArray(0)

        fun feed(data: ByteArray): List<Msg> {
            buf += data
            val out = ArrayList<Msg>()
            while (true) {
                val start = buf.indexOf(0x05.toByte())
                if (start < 0) { buf = ByteArray(0); return out }
                if (start > 0) buf = buf.copyOfRange(start, buf.size)
                if (buf.size < 6) return out
                val ln = buf.u16At(2)
                if (buf.size < 4 + ln) return out
                out += Msg(buf[1].toInt() and 0xFF, buf.u16At(4), buf.copyOfRange(6, maxOf(6, 4 + ln)))
                buf = buf.copyOfRange(4 + ln, buf.size)
            }
        }
    }
}

/** Outside control modes (DeviceMmiConstants OUTSIDE_CTRL_*, OutsideCtrl.getModeByte). */
enum class NoiseMode(val code: Int, val label: String) {
    OFF(0, "Off"), NOISE_CANCELLING(1, "Noise cancelling"), AMBIENT(2, "Ambient");
    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } }
}

/**
 * Ambient sound type, with the music mode the Technics app always pairs it with (DeviceMmiConstants AMBIENT_MODE_*,
 * AMBIENT_FOR_MUSIC_MODE_*: Transparent = music plays, Attention = music stops). Texts from the Technics app.
 */
enum class AmbientType(val code: Int, val music: Int, val label: String, val about: String) {
    TRANSPARENT(0, 0, "Transparent", "Lets in all sounds around you. Music won't pause."),
    ATTENTION(1, 1, "Attention", "Emphasizes voices and announcements around you. Switching to Ambient stops the " +
        "audio: press Play to resume.");
    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } }
}

/** Touch gestures on the earbuds that change noise control (KeyCustomizeManager.KeyMapping 32–35), for music playback. */
object Touch {
    val FUNCTIONS = mapOf(32 to "noise cancelling", 33 to "ambient", 34 to "noise control off", 35 to "switch noise control")
    val GESTURES = listOf("Tap", "Double-tap", "Triple-tap", "Touch and hold")

    /** "Touch and hold left: switch noise control" lines from the music keymaps of the left and right earbud. */
    fun noiseGestures(left: ByteArray?, right: ByteArray?): List<String> =
        listOf("left" to left, "right" to right).flatMap { (ear, km) ->
            if (km == null || km.size < 7) emptyList()
            else (0 until 4).mapNotNull { g -> FUNCTIONS[km[3 + g].toInt() and 0xFF]?.let { "${GESTURES[g]} $ear: $it" } }
        }

    /** The modes a "switch" gesture cycles through, from GET_OUTSIDE_TOGGLE's bits. */
    fun cycle(bits: Int) = buildList {
        if (bits and 2 != 0) add("noise cancelling"); if (bits and 4 != 0) add("ambient"); if (bits and 1 != 0) add("off")
    }
}

/**
 * The earbuds' noise control. [adaptive]: adaptive ANC on (the earbuds pick the NC level); [ambientType]: how
 * Ambient sounds. Null where the earbuds didn't answer.
 */
data class NoiseState(val mode: NoiseMode, val ncLevel: Int, val ambientLevel: Int, val adaptive: Boolean?,
                      val ambientType: AmbientType? = null)

/** Limits found by testing on the Mac (NOTES.md, "Hardware results"). */
object Limits {
    /** Largest RACE message that has worked; a 931-byte one crashed the earbuds. */
    const val MAX_MSG = 851
    /** 15 bands play cleanly; 16 crackled. */
    const val CLEAN_BANDS = 15
    /** Slider (UI) data has room for 9 bands. */
    const val APP_BANDS = 9
    val PARTNER = byteArrayOf(0x05, 0x06)

    fun previewBytes(blob: ByteArray) = Race.realtime(blob).size
    /** The biggest message of a save: the coefficient write relayed to the partner earbud. */
    fun saveBytes(slot: Int, blob: ByteArray) = Race.relay(PARTNER, Race.writeNvKey(Race.coefNvKey(slot), blob)).size
    /** Frame = 11 + R·(20n + 10) for R rate blocks of n bands. */
    fun maxBands(rates: Int, save: Boolean): Int {
        val budget = MAX_MSG - (if (save) 16 else 0)
        return minOf(CLEAN_BANDS, ((budget - 11) / rates - 10) / 20)
    }
}

/**
 * The three sample-rate sets presets use. 48 + 44.1 kHz is the default: with 13-band 96 kHz filters the earbuds
 * played too loud and swirling on LDAC 96 kHz ([Rates.riskyHigh]; NOTES 2026-12-04, superseding "Sample-rate sets").
 */
enum class RateSet(val label: String, val rates: List<Int>, val maxBands: Int, val about: String) {
    AAC_ONLY("48 + 44.1 kHz", listOf(2, 1), 15, "No 96 kHz filters. Plays right on AAC/SBC and on LDAC 96 kHz in listening tests"),
    AAC_LDAC("48 + 96 + 44.1 kHz", listOf(2, 6, 1), 13, "Has 96 kHz filters: keep to 9 bands. With 13 the earbuds played too loud and swirling on LDAC 96 kHz"),
    ALL("All rates", Rates.ORDER, 9, "All four rates, like the Technics app; 9 bands fit its sliders");

    companion object {
        val DEFAULT = AAC_ONLY
        fun of(rates: List<Int>) = entries.firstOrNull { it.rates == rates }
    }
}
