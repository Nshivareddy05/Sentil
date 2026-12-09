package com.sentinel.detector.domain.classifier

import com.sentinel.detector.domain.model.RiskLevel

data class SignalGraphPoint(
    val timestampMillis: Long,
    val levelPercent: Int,
    val riskLevel: RiskLevel,
    val label: String?
)

data class SignalGraphState(
    val points: List<SignalGraphPoint> = emptyList(),
    val currentPercent: Int = 0,
    val currentRisk: RiskLevel = RiskLevel.LOW,
    val latestAlertLabel: String? = null,
    val totalSpikes: Int = 0
)

/**
 * Pure Kotlin rolling timeline tracker for the live detection graph and beep cooldown.
 */
class DetectionSignalTracker(
    private val maxPoints: Int = 40,
    private val cameraBeepCooldownMs: Long = 1800L
) {
    private val points = ArrayDeque<SignalGraphPoint>(maxPoints)
    private val alertedWirelessIds = mutableSetOf<String>()
    private var lastCameraBeepAtMs: Long = 0L
    private var totalSpikes: Int = 0

    data class SampleOutcome(
        val state: SignalGraphState,
        val shouldBeep: Boolean,
        val isHighUrgency: Boolean
    )

    fun recordSample(
        nowMillis: Long,
        levelPercent: Int,
        riskLevel: RiskLevel,
        label: String?,
        newWirelessAlertId: String? = null,
        fromActiveCamera: Boolean = false
    ): SampleOutcome {
        val clamped = levelPercent.coerceIn(0, 100)
        val point = SignalGraphPoint(
            timestampMillis = nowMillis,
            levelPercent = clamped,
            riskLevel = riskLevel,
            label = label
        )
        if (points.size >= maxPoints) {
            points.removeFirst()
        }
        points.addLast(point)

        var shouldBeep = false
        if (riskLevel != RiskLevel.LOW) {
            if (newWirelessAlertId != null) {
                if (alertedWirelessIds.add(newWirelessAlertId)) {
                    shouldBeep = true
                    totalSpikes++
                }
            } else if (fromActiveCamera) {
                if (nowMillis - lastCameraBeepAtMs >= cameraBeepCooldownMs) {
                    lastCameraBeepAtMs = nowMillis
                    shouldBeep = true
                    totalSpikes++
                }
            }
        }

        val latestLabel = if (riskLevel != RiskLevel.LOW) label else null
        return SampleOutcome(
            state = SignalGraphState(
                points = points.toList(),
                currentPercent = clamped,
                currentRisk = riskLevel,
                latestAlertLabel = latestLabel,
                totalSpikes = totalSpikes
            ),
            shouldBeep = shouldBeep,
            isHighUrgency = riskLevel == RiskLevel.HIGH
        )
    }

    fun reset() {
        points.clear()
        alertedWirelessIds.clear()
        lastCameraBeepAtMs = 0L
        totalSpikes = 0
    }
}
