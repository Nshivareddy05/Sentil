package com.sentinel.detector.scanner

import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Emits a short, crisp beep when a camera-type indicator or strong sweep spike is detected.
 * Uses STREAM_MUSIC so alerts remain audible even when phone notifications are on vibrate.
 */
class BeepAlertManager {

    private var toneGenerator: ToneGenerator? = null

    @Synchronized
    fun playDetectionBeep(isHighRisk: Boolean) {
        runCatching {
            val tg = toneGenerator ?: ToneGenerator(AudioManager.STREAM_MUSIC, 68).also {
                toneGenerator = it
            }
            val tone = if (isHighRisk) {
                ToneGenerator.TONE_PROP_BEEP2
            } else {
                ToneGenerator.TONE_PROP_BEEP
            }
            tg.startTone(tone, if (isHighRisk) 170 else 100)
        }
    }

    @Synchronized
    fun release() {
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
