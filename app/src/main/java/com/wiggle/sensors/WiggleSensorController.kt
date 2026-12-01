package com.wiggle.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.wiggle.engine.WiggleEngine
import kotlin.math.abs
import kotlin.math.sqrt

class WiggleSensorController(
    context: Context,
    private val engine: WiggleEngine
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val linearAccelSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val fallbackAccelSensor: Sensor? =
        if (linearAccelSensor == null) sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private var isRunning = false

    // High-pass filter state when falling back to raw accelerometer
    private val gravity = FloatArray(3)
    private var hasGravityInit = false

    // Rotation baseline for natural relative tilt that settles back to rest
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private var hasTiltBaseline = false
    private var baselinePitch = 0f
    private var baselineRoll = 0f
    private var lastSentTiltX = 0f
    private var lastSentTiltY = 0f

    fun start() {
        if (isRunning) return
        isRunning = true
        hasGravityInit = false
        hasTiltBaseline = false

        linearAccelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        } ?: fallbackAccelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }

        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val mag = sqrt(ax * ax + ay * ay)
                if (mag > SHAKE_DEADZONE) {
                    // Negative sign gives inertial lag opposite to hand movement
                    engine.onLinearAcceleration(-ax * 0.45f, -ay * 0.45f)
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val alpha = 0.85f
                if (!hasGravityInit) {
                    gravity[0] = event.values[0]
                    gravity[1] = event.values[1]
                    gravity[2] = event.values[2]
                    hasGravityInit = true
                    return
                }
                gravity[0] = alpha * gravity[0] + (1f - alpha) * event.values[0]
                gravity[1] = alpha * gravity[1] + (1f - alpha) * event.values[1]
                gravity[2] = alpha * gravity[2] + (1f - alpha) * event.values[2]

                val ax = event.values[0] - gravity[0]
                val ay = event.values[1] - gravity[1]
                val mag = sqrt(ax * ax + ay * ay)
                if (mag > SHAKE_DEADZONE) {
                    engine.onLinearAcceleration(-ax * 0.45f, -ay * 0.45f)
                }
            }

            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                val pitch = orientation[1]
                val roll = orientation[2]

                if (!hasTiltBaseline) {
                    baselinePitch = pitch
                    baselineRoll = roll
                    hasTiltBaseline = true
                    return
                }

                // Slowly adapt baseline so holding the phone steady allows Sleep-on-Idle
                baselinePitch += (pitch - baselinePitch) * 0.03f
                baselineRoll += (roll - baselineRoll) * 0.03f

                var tiltX = (roll - baselineRoll) * 0.25f
                var tiltY = -(pitch - baselinePitch) * 0.25f

                if (abs(tiltX) < TILT_DEADZONE) tiltX = 0f
                if (abs(tiltY) < TILT_DEADZONE) tiltY = 0f

                if (abs(tiltX - lastSentTiltX) > TILT_EPSILON ||
                    abs(tiltY - lastSentTiltY) > TILT_EPSILON
                ) {
                    lastSentTiltX = tiltX
                    lastSentTiltY = tiltY
                    engine.onRotationTilt(tiltX, tiltY)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val SHAKE_DEADZONE = 0.40f
        private const val TILT_DEADZONE = 0.004f
        private const val TILT_EPSILON = 0.003f
    }
}
