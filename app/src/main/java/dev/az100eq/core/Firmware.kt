package dev.az100eq.core

/**
 * Firmware notices posted by the Technics app, and the post-update slot check.
 * Notification ids and the tag come from the Technics app (Constants.NotificationId, NotificationManager):
 * language-independent, unlike the texts.
 */
object Firmware {
    const val TECHNICS_PACKAGE = "com.panasonic.technicsaudioconnect"

    enum class Notice(val label: String) {
        ANNOUNCED("firmware update announced"),        // FCM push, tag FirmwareUpgradeTag, id 7
        DOWNLOADED("new firmware ready to install"),   // NEW_FW_NOTIFICATION_ID 2
        UPDATING("firmware update in progress"),       // FW_UPDATE_NOTIFICATION_ID 3
        COMPLETE("firmware update complete"),          // FW_COMPLETE_NOTIFICATION_ID 4
    }

    /** Debug builds also accept `adb shell cmd notification post <tag> <text>` with tag az100test:<notice>. */
    const val TEST_PACKAGE = "com.android.shell"
    const val TEST_TAG_PREFIX = "az100test:"

    fun classify(pkg: String, id: Int, tag: String?, allowTest: Boolean = false): Notice? {
        if (allowTest && pkg == TEST_PACKAGE && tag != null && tag.startsWith(TEST_TAG_PREFIX))
            return Notice.entries.firstOrNull { it.name.equals(tag.removePrefix(TEST_TAG_PREFIX), ignoreCase = true) }
        if (pkg != TECHNICS_PACKAGE) return null
        if (tag == "FirmwareUpgradeTag") return Notice.ANNOUNCED
        return when (id) {
            2 -> Notice.DOWNLOADED
            3 -> Notice.UPDATING
            4 -> Notice.COMPLETE
            7 -> Notice.ANNOUNCED
            else -> null
        }
    }

    /** "JNZ1ZE 1.040" for both earbuds, or "a / b" when they differ. */
    fun versionKey(agent: String?, partner: String?): String? = when {
        agent == null -> null
        partner == null || partner == agent -> agent
        else -> "$agent / $partner"
    }

    enum class SlotState { SAME, CHANGED, PARTNER_DIFFERS, NO_BASELINE, UNREADABLE }

    data class SlotReport(
        val slot: Int,
        val state: SlotState,
        /** Name of a preset with exactly the baseline's bytes: what to re-save to restore the slot. */
        val restoreName: String?,
        /** Name of a preset with exactly the current bytes, if any. */
        val nowName: String?,
    )

    /**
     * Compare a slot read back now (both earbuds) with the snapshot taken before. [known] maps coefficient hex to a
     * preset name (the app's own favourite records first, then the library).
     */
    fun compare(slot: Int, baseline: String?, agent: String?, partner: String?, known: Map<String, String>): SlotReport {
        val state = when {
            agent == null -> SlotState.UNREADABLE
            partner != null && partner != agent -> SlotState.PARTNER_DIFFERS
            baseline == null -> SlotState.NO_BASELINE
            agent == baseline -> SlotState.SAME
            else -> SlotState.CHANGED
        }
        val restore = if (state == SlotState.SAME || baseline == null) null else known[baseline]
        return SlotReport(slot, state, restore, agent?.let { known[it] })
    }
}
