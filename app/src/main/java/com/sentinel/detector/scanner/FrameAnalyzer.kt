package com.sentinel.detector.scanner

import com.sentinel.detector.domain.model.HotspotRegion
import kotlin.math.max

data class FrameAnalysisResult(
    val hotspots: List<HotspotRegion>,
    val peakLuminance: Int,
    val meanLuminance: Int
)

/**
 * Circular-peak luminance analyzer for YUV_420_888 Y-plane buffers.
 * Requires a bright center that is darker on ALL FOUR sides (N, S, E, W) so bright
 * walls, laptop screens, and linear desk/bezel reflections are ignored while compact
 * round lens glints or IR point emitters are highlighted.
 */
object FrameAnalyzer {

    fun analyzeLuminancePlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        sensitivity: Float,
        isInfraredMode: Boolean,
        sensorOrientation: Int,
        mirrorHorizontal: Boolean
    ): FrameAnalysisResult {
        if (width <= 36 || height <= 36 || yBytes.isEmpty()) {
            return FrameAnalysisResult(emptyList(), 0, 0)
        }

        val clampedSens = sensitivity.coerceIn(0.1f, 1.0f)
        // High threshold for compact specular glints / IR dots
        val luminanceThreshold = if (isInfraredMode) {
            (236 - (clampedSens * 50)).toInt().coerceIn(170, 245)
        } else {
            (234 - (clampedSens * 54)).toInt().coerceIn(170, 244)
        }
        val minAllSidesContrast = if (isInfraredMode) {
            (68 - (clampedSens * 28)).toInt().coerceIn(32, 85)
        } else {
            (78 - (clampedSens * 32)).toInt().coerceIn(38, 92)
        }

        val step = 2
        val radius = 12
        var sumY = 0L
        var countY = 0
        var peakY = 0

        data class Candidate(val x: Int, val y: Int, val lum: Int, val minContrast: Int)
        val candidates = mutableListOf<Candidate>()

        fun sampleY(x: Int, y: Int): Int {
            val idx = y * rowStride + x * pixelStride
            return if (idx in yBytes.indices) (yBytes[idx].toInt() and 0xFF) else 0
        }

        var y = radius
        while (y < height - radius) {
            var x = radius
            while (x < width - radius) {
                val lum = sampleY(x, y)
                sumY += lum
                countY++
                if (lum > peakY) peakY = lum

                if (lum >= luminanceThreshold) {
                    val left = sampleY(x - radius, y)
                    val right = sampleY(x + radius, y)
                    val top = sampleY(x, y - radius)
                    val bottom = sampleY(x, y + radius)
                    val brightestNeighbor = max(max(left, right), max(top, bottom))
                    val minContrast = lum - brightestNeighbor
                    if (minContrast >= minAllSidesContrast) {
                        candidates.add(Candidate(x, y, lum, minContrast))
                    }
                }
                x += step
            }
            y += step
        }

        val meanY = if (countY > 0) (sumY / countY).toInt() else 0

        val clustered = mutableListOf<HotspotRegion>()
        val minDistNormSq = 0.10f * 0.10f

        for (cand in candidates.sortedByDescending { it.lum + it.minContrast }) {
            val (normX, normY) = mapSensorToDisplay(
                rawX = cand.x.toFloat() / width,
                rawY = cand.y.toFloat() / height,
                sensorOrientation = sensorOrientation,
                mirrorHorizontal = mirrorHorizontal
            )

            val overlapsExisting = clustered.any { existing ->
                val dx = existing.normalizedX - normX
                val dy = existing.normalizedY - normY
                (dx * dx + dy * dy) < minDistNormSq
            }
            if (!overlapsExisting) {
                clustered.add(
                    HotspotRegion(
                        normalizedX = normX,
                        normalizedY = normY,
                        normalizedRadius = (0.038f + (cand.minContrast / 480f)).coerceIn(0.035f, 0.085f),
                        intensity = cand.lum / 255f,
                        contrastScore = cand.minContrast / 255f
                    )
                )
                if (clustered.size >= 6) break
            }
        }

        return FrameAnalysisResult(
            hotspots = clustered,
            peakLuminance = peakY,
            meanLuminance = meanY
        )
    }

    private fun mapSensorToDisplay(
        rawX: Float,
        rawY: Float,
        sensorOrientation: Int,
        mirrorHorizontal: Boolean
    ): Pair<Float, Float> {
        val (rx, ry) = when (((sensorOrientation % 360) + 360) % 360) {
            90 -> (1f - rawY) to rawX
            180 -> (1f - rawX) to (1f - rawY)
            270 -> rawY to (1f - rawX)
            else -> rawX to rawY
        }
        val finalX = if (mirrorHorizontal) (1f - rx) else rx
        return finalX.coerceIn(0.02f, 0.98f) to ry.coerceIn(0.02f, 0.98f)
    }
}
