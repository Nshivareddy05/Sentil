package com.sentinel.detector

import com.sentinel.detector.scanner.FrameAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameAnalyzerTest {

    @Test
    fun `uniform bright wall produces zero hotspots`() {
        val width = 120
        val height = 120
        val bytes = ByteArray(width * height) { 245.toByte() }

        val result = FrameAnalyzer.analyzeLuminancePlane(
            yBytes = bytes,
            width = width,
            height = height,
            rowStride = width,
            pixelStride = 1,
            sensitivity = 0.7f,
            isInfraredMode = false,
            sensorOrientation = 0,
            mirrorHorizontal = false
        )

        assertTrue(result.hotspots.isEmpty())
        assertEquals(245, result.peakLuminance)
    }

    @Test
    fun `tiny 3x3 webcam glint inside dark bezel is detected`() {
        val width = 120
        val height = 120
        val bytes = ByteArray(width * height) { 28.toByte() }
        // Tiny 3x3 lens glint centered at (60, 60)
        for (dy in 59..61) {
            for (dx in 59..61) {
                bytes[dy * width + dx] = 205.toByte()
            }
        }

        val result = FrameAnalyzer.analyzeLuminancePlane(
            yBytes = bytes,
            width = width,
            height = height,
            rowStride = width,
            pixelStride = 1,
            sensitivity = 0.65f,
            isInfraredMode = false,
            sensorOrientation = 0,
            mirrorHorizontal = false
        )

        assertEquals(1, result.hotspots.size)
        assertEquals(205, result.peakLuminance)
        val spot = result.hotspots.first()
        assertTrue(spot.normalizedX in 0.4f..0.6f)
        assertTrue(spot.normalizedY in 0.4f..0.6f)
    }

    @Test
    fun `wider 8x8 lens reflection inside dark bezel is also detected`() {
        val width = 120
        val height = 120
        val bytes = ByteArray(width * height) { 30.toByte() }
        for (dy in 56..63) {
            for (dx in 56..63) {
                bytes[dy * width + dx] = 225.toByte()
            }
        }

        val result = FrameAnalyzer.analyzeLuminancePlane(
            yBytes = bytes,
            width = width,
            height = height,
            rowStride = width,
            pixelStride = 1,
            sensitivity = 0.65f,
            isInfraredMode = false,
            sensorOrientation = 0,
            mirrorHorizontal = false
        )

        assertEquals(1, result.hotspots.size)
        assertEquals(225, result.peakLuminance)
    }

    @Test
    fun `linear bright monitor edge produces zero hotspots`() {
        val width = 120
        val height = 120
        val bytes = ByteArray(width * height) { 30.toByte() }
        // Bright horizontal bar (like a laptop screen bezel edge) -> not a round lens!
        for (dy in 58..61) {
            for (dx in 10..110) {
                bytes[dy * width + dx] = 245.toByte()
            }
        }

        val result = FrameAnalyzer.analyzeLuminancePlane(
            yBytes = bytes,
            width = width,
            height = height,
            rowStride = width,
            pixelStride = 1,
            sensitivity = 0.65f,
            isInfraredMode = false,
            sensorOrientation = 0,
            mirrorHorizontal = false
        )

        assertTrue(result.hotspots.isEmpty())
    }

    @Test
    fun `empty frame returns safe empty result`() {
        val result = FrameAnalyzer.analyzeLuminancePlane(
            yBytes = ByteArray(0),
            width = 0,
            height = 0,
            rowStride = 0,
            pixelStride = 1,
            sensitivity = 0.5f,
            isInfraredMode = true,
            sensorOrientation = 90,
            mirrorHorizontal = true
        )
        assertTrue(result.hotspots.isEmpty())
        assertEquals(0, result.peakLuminance)
    }
}
