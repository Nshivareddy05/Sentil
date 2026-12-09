package com.sentinel.detector.scanner

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

data class MagnetometerState(
    val isAvailable: Boolean = false,
    val isActive: Boolean = false,
    val magnitudeUt: Float = 0f,
    val baselineUt: Float = 45f,
    val deltaUt: Float = 0f
)

/**
 * Adaptive magnetic field anomaly monitor (in uT).
 * Tracks an exponential moving baseline when in normal ambient fields (~25-70 uT)
 * so moving away from a laptop does not leave the meter permanently stuck high.
 */
class MagnetometerMonitor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val magSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val _state = MutableStateFlow(MagnetometerState(isAvailable = magSensor != null))
    val state: StateFlow<MagnetometerState> = _state.asStateFlow()

    private var adaptiveBaseline = 45f
    private var initialized = false

    fun start() {
        val sensor = magSensor ?: return
        initialized = false
        sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        _state.value = _state.value.copy(isActive = true)
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        _state.value = _state.value.copy(isActive = false)
    }

    fun resetBaseline() {
        val current = _state.value.magnitudeUt
        if (current > 0f) {
            adaptiveBaseline = current
            _state.value = _state.value.copy(baselineUt = adaptiveBaseline, deltaUt = 0f)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_MAGNETIC_FIELD) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val mag = sqrt(x * x + y * y + z * z)

        if (!initialized) {
            adaptiveBaseline = mag.coerceIn(25f, 75f)
            initialized = true
        } else {
            // Adapt gently toward ambient field so room movement stays calm unless a sharp localized spike occurs
            val alpha = if (abs(mag - adaptiveBaseline) < 25f) 0.12f else 0.025f
            adaptiveBaseline = adaptiveBaseline * (1f - alpha) + mag * alpha
        }

        val delta = abs(mag - adaptiveBaseline)
        _state.value = MagnetometerState(
            isAvailable = true,
            isActive = true,
            magnitudeUt = mag,
            baselineUt = adaptiveBaseline,
            deltaUt = delta
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
