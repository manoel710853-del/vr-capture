package com.example.vrcapture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.Matrix
import android.view.Surface

/**
 * Lê o giroscópio do celular e entrega uma matriz 4x4 (coluna-maior, pronta para o OpenGL)
 * que leva do mundo para a orientação atual da cabeça.
 */
class HeadTracker(
    context: Context,
    private val displayRotation: () -> Int
) : SensorEventListener {

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? =
        sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private val raw = FloatArray(16)
    private val remapped = FloatArray(16)

    /** Vira true depois da primeira leitura do sensor. */
    @Volatile
    var ready = false
        private set

    @Volatile
    var matrix: FloatArray = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        private set

    fun start() {
        sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(raw, event.values)
        // Ajusta os eixos para o celular deitado (paisagem)
        val (axisX, axisY) = if (displayRotation() == Surface.ROTATION_270) {
            SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
        } else {
            SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
        }
        SensorManager.remapCoordinateSystem(raw, axisX, axisY, remapped)
        matrix = remapped.copyOf()
        ready = true
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
