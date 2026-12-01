package com.wiggle.sensors

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class WiggleHaptics(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val supportsLowTick: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) == true

    private val supportsTick: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) == true

    private val supportsClick: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK) == true

    private var lastHapticTimeMs = 0L

    fun onTapDown(enabled: Boolean) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (!canTrigger(45L)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsLowTick) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.45f)
                .compose()
            vib.vibrate(effect)
        } else {
            vib.vibrate(VibrationEffect.createOneShot(12L, 70))
        }
    }

    fun onTensionPeak(enabled: Boolean, strength: Float) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (!canTrigger(90L)) return

        val scale = strength.coerceIn(0.25f, 1.0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale * 0.65f)
                .compose()
            vib.vibrate(effect)
        } else {
            vib.vibrate(VibrationEffect.createOneShot(14L, (60 + 90 * scale).toInt()))
        }
    }

    fun onReleaseSnap(enabled: Boolean, strength: Float = 0.8f) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (!canTrigger(50L)) return

        val scale = strength.coerceIn(0.3f, 1.0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClick) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale * 0.85f)
                .compose()
            vib.vibrate(effect)
        } else {
            vib.vibrate(VibrationEffect.createOneShot(18L, (80 + 120 * scale).toInt()))
        }
    }

    private fun canTrigger(cooldownMs: Long): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastHapticTimeMs < cooldownMs) return false
        lastHapticTimeMs = now
        return true
    }
}
