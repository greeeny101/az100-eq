package dev.az100eq.core

import dev.az100eq.core.Firmware.Notice
import dev.az100eq.core.Firmware.SlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirmwareTest {
    private val t = Firmware.TECHNICS_PACKAGE

    @Test fun classifiesTechnicsNotices() {
        assertEquals(Notice.ANNOUNCED, Firmware.classify(t, 7, "FirmwareUpgradeTag"))
        assertEquals(Notice.ANNOUNCED, Firmware.classify(t, 99, "FirmwareUpgradeTag"))
        assertEquals(Notice.DOWNLOADED, Firmware.classify(t, 2, null))
        assertEquals(Notice.UPDATING, Firmware.classify(t, 3, null))
        assertEquals(Notice.COMPLETE, Firmware.classify(t, 4, null))
        assertNull(Firmware.classify(t, 1, null))   // background service notification
        assertNull(Firmware.classify(t, 11, null))  // voice guidance update
        assertNull(Firmware.classify("com.other", 4, null))
    }

    @Test fun testHookOnlyWhenAllowed() {
        assertNull(Firmware.classify(Firmware.TEST_PACKAGE, 1, "az100test:complete"))
        assertEquals(Notice.COMPLETE, Firmware.classify(Firmware.TEST_PACKAGE, 1, "az100test:complete", allowTest = true))
        assertNull(Firmware.classify(Firmware.TEST_PACKAGE, 1, "other", allowTest = true))
    }

    @Test fun versionKey() {
        assertEquals("JNZ1ZE 1.040", Firmware.versionKey("JNZ1ZE 1.040", "JNZ1ZE 1.040"))
        assertEquals("JNZ1ZE 1.040", Firmware.versionKey("JNZ1ZE 1.040", null))
        assertEquals("A / B", Firmware.versionKey("A", "B"))
        assertNull(Firmware.versionKey(null, "B"))
    }

    @Test fun slotComparison() {
        val known = mapOf("aa" to "draft_v2_15", "bb" to "draft_v3_13")
        assertEquals(SlotState.SAME, Firmware.compare(2, "aa", "aa", "aa", known).state)
        Firmware.compare(2, "aa", "cc", "cc", known).let {
            assertEquals(SlotState.CHANGED, it.state); assertEquals("draft_v2_15", it.restoreName); assertNull(it.nowName)
        }
        assertEquals(SlotState.PARTNER_DIFFERS, Firmware.compare(2, "aa", "aa", "bb", known).state)
        assertEquals(SlotState.NO_BASELINE, Firmware.compare(2, null, "aa", "aa", known).state)
        assertEquals(SlotState.UNREADABLE, Firmware.compare(2, "aa", null, null, known).state)
        assertEquals(SlotState.SAME, Firmware.compare(2, "aa", "aa", null, known).state) // partner didn't answer
    }
}
