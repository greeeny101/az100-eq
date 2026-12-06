package dev.az100eq.bt

import dev.az100eq.core.AmbientType
import dev.az100eq.core.Coef
import dev.az100eq.core.Limits
import dev.az100eq.core.NoiseMode
import dev.az100eq.core.NoiseState
import dev.az100eq.core.Preset
import dev.az100eq.core.Race
import dev.az100eq.core.Touch
import dev.az100eq.core.hex
import dev.az100eq.core.u16At
import java.io.IOException

class StepFailed(msg: String) : IOException(msg)

/** Why a save stopped before writing anything. */
const val NO_PARTNER = "the second earbud isn't connected. Put both earbuds in your ears and try again"

/** A real partner address: GET_PARTNER answers 00 00 when there is no second earbud to relay to. */
fun isPartner(p: ByteArray?) = p != null && p.size >= 2 && p.any { it != 0.toByte() }

/** Battery levels in percent (null = not answered). [agentRight]: the earbud the phone talks to is the right one. */
data class Battery(val left: Int?, val right: Int?, val case: Int?, val agentRight: Boolean?) {
    /** The same, with [level] for the agent (role 0) or partner (role 1) earbud; null = not known (ring greyed). */
    fun withRole(role: Int, level: Int?): Battery {
        val isRight = if (role == 0) agentRight ?: return this else !(agentRight ?: return this)
        return if (isRight) copy(right = level) else copy(left = level)
    }
}

data class EarbudStatus(
    val mode: Int?,
    val partner: ByteArray,
    val fwAgent: String?,
    val fwPartner: String?,
    val slotsUi: Map<Int, Coef.UiData?>,
)

/** The EQ operations of az100eq.py (status, preview, save, mode) over a [Link]. Blocking. */
class Earbuds(private val link: Link, private val log: (String) -> Unit) {

    fun readMode(): Int? = link.request(Race.getMode()).lastOrNull()?.toInt()?.and(0xFF)

    fun partner(): ByteArray = link.request(Race.getPartner())

    /**
     * The partner earbud's relay address (05 06), or null when the earbuds report none: they answer 00 00 while the
     * second earbud is out of reach (in the case, or its link dropped). Asks up to [tries] times, as a dropped link
     * often comes back within a second.
     */
    fun partnerOrNull(tries: Int = 3): ByteArray? {
        repeat(tries) { i ->
            val p = partner()
            if (isPartner(p)) return p
            if (i < tries - 1) Thread.sleep(500)
        }
        return null
    }

    fun readNvKey(key: Int): ByteArray? {
        val p = link.request(Race.readNvKey(key))
        if (p.size < 2) return null
        val n = p.u16At(0)
        return if (n == 0 || p.size < 2 + n) null else p.copyOfRange(2, 2 + n)
    }

    /** The whole READ_NVKEY reply payload (status/length first), for exploring unknown keys. */
    fun readNvKeyRaw(key: Int): ByteArray = link.request(Race.readNvKey(key), 1500)

    fun readSlotUi(slot: Int): Coef.UiData? = readNvKey(Race.uiNvKey(slot))?.let { Coef.decodeUi(it) }

    /** Firmware version (RACE 0x1C07, from libmmi's MmiStageGetFwVersion). Null if the earbuds don't answer. */
    fun firmwareVersion(partner: Boolean): String? {
        val which = if (partner) 1 else 0
        return try {
            link.send(Race.getFwVersion(partner))
            val p = link.waitFor(Race.IND, Race.GET_FW_VERSION, 2500) { it.size >= 3 && it[1].toInt() == which }
            if (p[0].toInt() != 0) return "status ${p[0]}"
            val n = p[2].toInt() and 0xFF
            String(p.copyOfRange(3, minOf(p.size, 3 + n)), Charsets.US_ASCII).trimEnd('\u0000').trim()
        } catch (e: RaceTimeout) {
            log("firmware version (${if (partner) "partner" else "agent"}): ${e.message}")
            null
        }
    }

    fun status(): EarbudStatus {
        val mode = readMode()
        val partner = partner()
        val fwA = firmwareVersion(false)
        val fwP = if (isPartner(partner)) firmwareVersion(true) else null
        val slots = (1..3).associateWith { readSlotUi(it) }
        return EarbudStatus(mode, partner, fwA, fwP, slots)
    }

    /** Noise control (outside control + adaptive ANC), as the Technics app reads it. Null if the earbuds don't answer. */
    fun readNoise(): NoiseState? {
        val p = try { link.request(Race.getOutsideCtrl(), 2000) } catch (e: RaceTimeout) { log("noise control: ${e.message}"); return null }
        log("outside control reply: ${p.hex()}")
        if (p.size < 4 || p[0].toInt() != 0) return null
        val mode = NoiseMode.of(p[1].toInt() and 0xFF) ?: run { log("unknown noise mode ${p[1]}"); return null }
        val adaptive = try {
            val a = link.request(Race.getAdaptiveAnc(), 2000)
            log("adaptive ANC reply: ${a.hex()}")
            // StageGetAdaptiveAnc reads two bytes; the first is the status as in the other replies
            if (a.size >= 2 && a[0].toInt() == 0) a[1].toInt() == 1 else null
        } catch (e: RaceTimeout) { log("adaptive ANC: ${e.message}"); null }
        val ambientType = try {
            val a = link.request(Race.getAmbientMode(), 2000)
            log("ambient mode reply: ${a.hex()}")
            if (a.size >= 2 && a[0].toInt() == 0) AmbientType.of(a[1].toInt() and 0xFF) else null
        } catch (e: RaceTimeout) { log("ambient mode: ${e.message}"); null }
        return NoiseState(mode, p[2].toInt() and 0xFF, p[3].toInt() and 0xFF, adaptive, ambientType)
    }

    /** Left, right and case battery, as the Technics app reads them. Read-only; parts the earbuds don't answer are null. */
    /** Ask for one earbud's battery; the level arrives as a TWS_GET_BATTERY indication (onIndication handles it). */
    fun askBattery(partner: Boolean) = link.send(Race.getBattery(partner))

    fun readBattery(): Battery {
        val agentRight = try {
            val p = link.request(Race.checkAgentChannel(), 2000)
            log("agent channel reply: ${p.hex()}")
            if (p.size >= 2 && p[0].toInt() == 0) p[1].toInt() == 1 else null
        } catch (e: RaceTimeout) { log("agent channel: ${e.message}"); null }
        fun level(partner: Boolean): Int? = try {
            link.send(Race.getBattery(partner))
            val role = if (partner) 1 else 0
            val p = link.waitFor(Race.IND, Race.TWS_GET_BATTERY, 2500) { it.size >= 3 && it[1].toInt() == role }
            log("battery ${if (partner) "partner" else "agent"}: ${p.hex()}")
            if (p[0].toInt() == 0) (p[2].toInt() and 0xFF).takeIf { it in 0..100 } else null
        } catch (e: RaceTimeout) { log("battery: ${e.message}"); null }
        val agent = level(false)
        val partner = level(true)
        val case = try {
            val p = link.request(Race.getCradleBattery(), 2000)
            log("case battery reply: ${p.hex()}")
            if (p.size >= 2 && p[0].toInt() == 0) (p[1].toInt() and 0xFF).takeIf { it in 0..100 } else null
        } catch (e: RaceTimeout) { log("case battery: ${e.message}"); null }
        var b = Battery(null, null, case, agentRight)
        agent?.let { b = b.withRole(0, it) }
        partner?.let { b = b.withRole(1, it) }
        return b
    }

    /** Which touch gestures change noise control, and what "switch" cycles through. Read-only; null parts if unanswered. */
    fun readTouch(): Pair<List<String>, List<String>?> {
        fun keymap(right: Boolean): ByteArray? = try {
            link.send(Race.getKeymap(right))
            val p = link.waitFor(Race.IND, Race.GET_KEYMAP, 2500) { it.size >= 2 && it[1].toInt() == (if (right) 1 else 0) }
            log("keymap ${if (right) "right" else "left"}: ${p.hex()}")
            if (p[0].toInt() == 0) p else null
        } catch (e: RaceTimeout) { log("keymap: ${e.message}"); null }
        val gestures = Touch.noiseGestures(keymap(false), keymap(true))
        val cycle = try {
            val p = link.request(Race.getOutsideToggle(), 2000)
            log("touch cycle reply: ${p.hex()}")
            if (p.size >= 2 && p[0].toInt() == 0) Touch.cycle(p[1].toInt() and 0xFF) else null
        } catch (e: RaceTimeout) { log("touch cycle: ${e.message}"); null }
        return gestures to cycle
    }

    fun setAmbientType(type: AmbientType) {
        val st = link.request(Race.setAmbientMode(type))
        if (st.isEmpty() || st[0].toInt() != 0) throw StepFailed("earbuds rejected the ambient type: ${st.hex()}")
    }

    fun setNoise(mode: NoiseMode, ncLevel: Int, ambientLevel: Int) {
        val st = link.request(Race.setOutsideCtrl(mode, ncLevel, ambientLevel))
        if (st.isEmpty() || st[0].toInt() != 0) throw StepFailed("earbuds rejected the noise setting: ${st.hex()}")
    }

    fun setAdaptiveAnc(on: Boolean) {
        val st = link.request(Race.setAdaptiveAnc(on))
        if (st.isEmpty() || st[0].toInt() != 0) throw StepFailed("earbuds rejected adaptive ANC: ${st.hex()}")
    }

    fun setMode(mode: Int): Int? {
        link.request(Race.setMode(mode))
        return readMode()
    }

    /** Live preview in custom slot [slot] (switches to it first). Not stored. */
    fun preview(preset: Preset, slot: Int, checkMode: Boolean = true) = previewBlob(preset.encode(), slot, checkMode)

    /** Live coefficient data for custom slot [slot] (switches to it first when [checkMode]). Not stored. */
    fun previewBlob(blob: ByteArray, slot: Int, checkMode: Boolean = true) {
        check(Limits.previewBytes(blob) <= Limits.MAX_MSG) { "preview message too big" }
        if (checkMode) {
            val want = Race.CUSTOM_MODE.getValue(slot)
            if (readMode() != want) link.request(Race.setMode(want))
        }
        val st = link.request(Race.realtime(blob))
        if (st.isEmpty() || st[0].toInt() != 0) throw StepFailed("earbuds rejected the preview: ${st.hex()}")
    }

    private fun check(step: String, payload: ByteArray, okFirst: Set<Int> = setOf(0)) {
        if (payload.isEmpty() || (payload[0].toInt() and 0xFF) !in okFirst)
            throw StepFailed("$step failed: ${payload.hex()} (nothing after this step was sent)")
    }

    /**
     * Store [preset] in custom slot [slot] on both earbuds, same sequence as the Technics app / Mac tool:
     * agent reclaim → write → save status, the same three relayed to the partner, slider data if 9 bands,
     * then switch to the slot and apply live.
     */
    fun save(preset: Preset, slot: Int, writeUi: Boolean, progress: (String) -> Unit) {
        val blob = preset.encode()
        check(Limits.saveBytes(slot, blob) <= Limits.MAX_MSG) { "save message too big" }
        // check for the second earbud before writing anything, so a save never lands on one earbud only
        val dst = partnerOrNull() ?: throw StepFailed(NO_PARTNER)
        val steps = Race.saveCoefSteps(slot, blob)
        val names = listOf("reclaim", "write coefficients", "save status")
        val oks = listOf(setOf(0, 1), setOf(0), setOf(0))
        for (i in steps.indices) check(names[i], link.request(steps[i]), oks[i])
        progress("stored on the first earbud")
        for (i in steps.indices) check("partner ${names[i]}", link.relayRequest(dst, steps[i]), oks[i])
        progress("stored on the second earbud")
        if (writeUi) {
            val ui = Race.saveUiSteps(slot, Coef.encodeUi(preset.bands))
            check("reclaim UI", link.request(ui[0]), setOf(0, 1))
            check("write UI", link.request(ui[1]))
            val dst2 = partnerOrNull() ?: throw StepFailed(NO_PARTNER)
            check("partner reclaim UI", link.relayRequest(dst2, ui[0]), setOf(0, 1))
            check("partner write UI", link.relayRequest(dst2, ui[1]))
            progress("slider data stored on both earbuds")
        }
        link.request(Race.setMode(Race.CUSTOM_MODE.getValue(slot)))
        check("apply", link.request(Race.realtime(blob)))
        progress("now playing custom $slot (mode reads back as ${readMode()})")
        val back = readSlotCoef(slot)
        val backP = readPartnerSlotCoef(dst, slot)
        progress("read back: first earbud ${verdict(back, blob)}, second earbud ${verdict(backP, blob)}")
        if (back?.contentEquals(blob) != true) throw StepFailed("read-back on the first earbud doesn't match what was written")
    }

    private fun verdict(got: ByteArray?, want: ByteArray) = when {
        got == null -> "no data"
        got.contentEquals(want) -> "matches (${got.size} bytes)"
        else -> "DIFFERS (${got.size} bytes)"
    }

    /** Same read on the partner earbud, via relay. Null if it doesn't answer. */
    fun readPartnerSlotCoef(dst: ByteArray, slot: Int): ByteArray? = try {
        val p = link.relayRequest(dst, Race.readNvKey(Race.coefNvKey(slot)))
        val n = if (p.size >= 2) p.u16At(0) else 0
        if (n == 0 || p.size < 2 + n) null else p.copyOfRange(2, 2 + n)
    } catch (e: IOException) {
        log("partner read of custom $slot: $e"); null
    }

    /** Read the coefficient NVKey of a slot back from the earbud the phone talks to. */
    fun readSlotCoef(slot: Int): ByteArray? = readNvKey(Race.coefNvKey(slot))
}
