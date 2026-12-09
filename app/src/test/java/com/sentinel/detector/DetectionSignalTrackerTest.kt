package com.sentinel.detector

import com.sentinel.detector.domain.classifier.DetectionSignalTracker
import com.sentinel.detector.domain.model.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionSignalTrackerTest {

    @Test
    fun `low risk sample keeps graph calm and does not beep`() {
        val tracker = DetectionSignalTracker()
        val outcome = tracker.recordSample(
            nowMillis = 1000L,
            levelPercent = 10,
            riskLevel = RiskLevel.LOW,
            label = null
        )
        assertFalse(outcome.shouldBeep)
        assertEquals(RiskLevel.LOW, outcome.state.currentRisk)
        assertEquals(0, outcome.state.totalSpikes)
    }

    @Test
    fun `new suspicious wireless device beeps once per device id`() {
        val tracker = DetectionSignalTracker()
        val first = tracker.recordSample(
            nowMillis = 1000L,
            levelPercent = 85,
            riskLevel = RiskLevel.HIGH,
            label = "IPC_4821",
            newWirelessAlertId = "wifi_ap_1"
        )
        val repeat = tracker.recordSample(
            nowMillis = 1300L,
            levelPercent = 85,
            riskLevel = RiskLevel.HIGH,
            label = "IPC_4821",
            newWirelessAlertId = "wifi_ap_1"
        )

        assertTrue(first.shouldBeep)
        assertTrue(first.isHighUrgency)
        assertFalse(repeat.shouldBeep)
        assertEquals(1, repeat.state.totalSpikes)
    }

    @Test
    fun `camera lens hotspot beeps with cooldown throttling`() {
        val tracker = DetectionSignalTracker(cameraBeepCooldownMs = 1500L)
        val first = tracker.recordSample(
            nowMillis = 2000L,
            levelPercent = 52,
            riskLevel = RiskLevel.MEDIUM,
            label = "Lens reflection",
            fromActiveCamera = true
        )
        val tooSoon = tracker.recordSample(
            nowMillis = 2600L,
            levelPercent = 55,
            riskLevel = RiskLevel.MEDIUM,
            label = "Lens reflection",
            fromActiveCamera = true
        )
        val afterCooldown = tracker.recordSample(
            nowMillis = 3600L,
            levelPercent = 55,
            riskLevel = RiskLevel.MEDIUM,
            label = "Lens reflection",
            fromActiveCamera = true
        )

        assertTrue(first.shouldBeep)
        assertFalse(tooSoon.shouldBeep)
        assertTrue(afterCooldown.shouldBeep)
        assertEquals(2, afterCooldown.state.totalSpikes)
    }
}
