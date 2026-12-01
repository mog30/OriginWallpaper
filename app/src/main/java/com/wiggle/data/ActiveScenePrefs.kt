package com.wiggle.data

import android.content.Context
import android.content.SharedPreferences
import com.wiggle.engine.AxisLock
import com.wiggle.engine.FpsLimitMode
import com.wiggle.engine.PhysicsParams
import com.wiggle.engine.Scene25DParams
import com.wiggle.engine.TapRippleStyle
import com.wiggle.layers.ClockFontStyle
import com.wiggle.layers.ClockVisualMode
import com.wiggle.ui.theme.AppLanguage

data class AppTriggerSettings(
    val hapticsEnabled: Boolean = true,
    val unlockBounceEnabled: Boolean = true,
    val chargerWaveEnabled: Boolean = true
)

data class ActiveSceneConfig(
    val physics: PhysicsParams = PhysicsParams(),
    val fpsMode: FpsLimitMode = FpsLimitMode.AUTO,
    val triggers: AppTriggerSettings = AppTriggerSettings(),
    val scene25D: Scene25DParams = Scene25DParams(),
    val clockFontStyle: ClockFontStyle = ClockFontStyle.ROUNDED,
    val clockVisualMode: ClockVisualMode = ClockVisualMode.GLASS,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM
)

class ActiveScenePrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ActiveSceneConfig {
        val defaults = PhysicsParams()
        val fpsName = prefs.getString(KEY_FPS_MODE, FpsLimitMode.AUTO.name)
        val fpsMode = FpsLimitMode.entries.firstOrNull { it.name == fpsName } ?: FpsLimitMode.AUTO

        val axisName = prefs.getString(KEY_AXIS_LOCK, defaults.axisLock.name)
        val axisLock = AxisLock.entries.firstOrNull { it.name == axisName } ?: defaults.axisLock

        val rippleStyleName = prefs.getString(KEY_TAP_RIPPLE_STYLE, defaults.tapRippleStyle.name)
        val rippleStyle = TapRippleStyle.entries.firstOrNull { it.name == rippleStyleName }
            ?: defaults.tapRippleStyle

        val fontName = prefs.getString(KEY_CLOCK_FONT, ClockFontStyle.ROUNDED.name)
        val clockFont = ClockFontStyle.entries.firstOrNull { it.name == fontName }
            ?: ClockFontStyle.ROUNDED

        val clockModeName = prefs.getString(KEY_CLOCK_MODE, ClockVisualMode.GLASS.name)
        val clockMode = ClockVisualMode.entries.firstOrNull { it.name == clockModeName }
            ?: ClockVisualMode.GLASS

        val langName = prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.name)
        val appLanguage = AppLanguage.entries.firstOrNull { it.name == langName }
            ?: AppLanguage.SYSTEM

        val physics = PhysicsParams(
            mass = prefs.getFloat(KEY_MASS, defaults.mass),
            stiffness = prefs.getFloat(KEY_STIFFNESS, defaults.stiffness),
            damping = prefs.getFloat(KEY_DAMPING, defaults.damping),
            wiggleStrength = prefs.getFloat(KEY_WIGGLE_STRENGTH, defaults.wiggleStrength),
            squashStretch = prefs.getFloat(KEY_SQUASH_STRETCH, defaults.squashStretch),
            maxDisplacement = prefs.getFloat(KEY_MAX_DISP, defaults.maxDisplacement),
            touchRadius = prefs.getFloat(KEY_TOUCH_RADIUS, defaults.touchRadius),
            gyroSensitivity = prefs.getFloat(KEY_GYRO_SENS, defaults.gyroSensitivity),
            edgePinBorder = prefs.getBoolean(KEY_EDGE_PIN, defaults.edgePinBorder),
            axisLock = axisLock,
            tapRippleEnabled = prefs.getBoolean(KEY_TAP_RIPPLE_ENABLED, defaults.tapRippleEnabled),
            tapRippleStyle = rippleStyle,
            tapRippleRadius = prefs.getFloat(KEY_TAP_RIPPLE_RADIUS, defaults.tapRippleRadius),
            tapRippleStrength = prefs.getFloat(KEY_TAP_RIPPLE_STRENGTH, defaults.tapRippleStrength),
            tapRippleDuration = prefs.getFloat(KEY_TAP_RIPPLE_DURATION, defaults.tapRippleDuration),
            chromaticAberrationEnabled = prefs.getBoolean(
                KEY_CHROMA_ENABLED,
                defaults.chromaticAberrationEnabled
            ),
            chromaticAberrationStrength = prefs.getFloat(
                KEY_CHROMA_STRENGTH,
                defaults.chromaticAberrationStrength
            ),
            glossIntensity = prefs.getFloat(KEY_GLOSS, defaults.glossIntensity),
            showDebugGrid = prefs.getBoolean(KEY_SHOW_GRID, defaults.showDebugGrid),
            showHeatmap = prefs.getBoolean(KEY_SHOW_HEATMAP, defaults.showHeatmap)
        )

        val triggers = AppTriggerSettings(
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            unlockBounceEnabled = prefs.getBoolean(KEY_UNLOCK_BOUNCE, true),
            chargerWaveEnabled = prefs.getBoolean(KEY_CHARGER_WAVE, true)
        )

        val dDefaults = Scene25DParams()
        val scene25D = Scene25DParams(
            enabled = prefs.getBoolean(KEY_25D_ENABLED, dDefaults.enabled),
            parallaxStrength = prefs.getFloat(KEY_25D_PARALLAX, dDefaults.parallaxStrength),
            clockEnabled = prefs.getBoolean(KEY_CLOCK_ENABLED, dDefaults.clockEnabled),
            clockYNorm = prefs.getFloat(KEY_CLOCK_Y, dDefaults.clockYNorm),
            clockScale = prefs.getFloat(KEY_CLOCK_SCALE, dDefaults.clockScale)
        )

        return ActiveSceneConfig(
            physics = physics,
            fpsMode = fpsMode,
            triggers = triggers,
            scene25D = scene25D,
            clockFontStyle = clockFont,
            clockVisualMode = clockMode,
            appLanguage = appLanguage
        )
    }

    fun save(config: ActiveSceneConfig) {
        val p = config.physics
        val d = config.scene25D
        prefs.edit()
            .putString(KEY_FPS_MODE, config.fpsMode.name)
            .putFloat(KEY_MASS, p.mass)
            .putFloat(KEY_STIFFNESS, p.stiffness)
            .putFloat(KEY_DAMPING, p.damping)
            .putFloat(KEY_WIGGLE_STRENGTH, p.wiggleStrength)
            .putFloat(KEY_SQUASH_STRETCH, p.squashStretch)
            .putFloat(KEY_MAX_DISP, p.maxDisplacement)
            .putFloat(KEY_TOUCH_RADIUS, p.touchRadius)
            .putFloat(KEY_GYRO_SENS, p.gyroSensitivity)
            .putBoolean(KEY_EDGE_PIN, p.edgePinBorder)
            .putString(KEY_AXIS_LOCK, p.axisLock.name)
            .putBoolean(KEY_TAP_RIPPLE_ENABLED, p.tapRippleEnabled)
            .putString(KEY_TAP_RIPPLE_STYLE, p.tapRippleStyle.name)
            .putFloat(KEY_TAP_RIPPLE_RADIUS, p.tapRippleRadius)
            .putFloat(KEY_TAP_RIPPLE_STRENGTH, p.tapRippleStrength)
            .putFloat(KEY_TAP_RIPPLE_DURATION, p.tapRippleDuration)
            .putBoolean(KEY_CHROMA_ENABLED, p.chromaticAberrationEnabled)
            .putFloat(KEY_CHROMA_STRENGTH, p.chromaticAberrationStrength)
            .putFloat(KEY_GLOSS, p.glossIntensity)
            .putBoolean(KEY_SHOW_GRID, p.showDebugGrid)
            .putBoolean(KEY_SHOW_HEATMAP, p.showHeatmap)
            .putBoolean(KEY_HAPTICS, config.triggers.hapticsEnabled)
            .putBoolean(KEY_UNLOCK_BOUNCE, config.triggers.unlockBounceEnabled)
            .putBoolean(KEY_CHARGER_WAVE, config.triggers.chargerWaveEnabled)
            .putBoolean(KEY_25D_ENABLED, d.enabled)
            .putFloat(KEY_25D_PARALLAX, d.parallaxStrength)
            .putBoolean(KEY_CLOCK_ENABLED, d.clockEnabled)
            .putFloat(KEY_CLOCK_Y, d.clockYNorm)
            .putFloat(KEY_CLOCK_SCALE, d.clockScale)
            .putString(KEY_CLOCK_FONT, config.clockFontStyle.name)
            .putString(KEY_CLOCK_MODE, config.clockVisualMode.name)
            .putString(KEY_APP_LANGUAGE, config.appLanguage.name)
            .apply()
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val PREFS_NAME = "wiggle_active_scene"
        private const val KEY_FPS_MODE = "fps_mode"
        private const val KEY_MASS = "mass"
        private const val KEY_STIFFNESS = "stiffness"
        private const val KEY_DAMPING = "damping"
        private const val KEY_WIGGLE_STRENGTH = "wiggle_strength"
        private const val KEY_SQUASH_STRETCH = "squash_stretch"
        private const val KEY_MAX_DISP = "max_disp"
        private const val KEY_TOUCH_RADIUS = "touch_radius"
        private const val KEY_GYRO_SENS = "gyro_sens"
        private const val KEY_EDGE_PIN = "edge_pin"
        private const val KEY_AXIS_LOCK = "axis_lock"
        private const val KEY_TAP_RIPPLE_ENABLED = "tap_ripple_enabled"
        private const val KEY_TAP_RIPPLE_STYLE = "tap_ripple_style"
        private const val KEY_TAP_RIPPLE_RADIUS = "tap_ripple_radius"
        private const val KEY_TAP_RIPPLE_STRENGTH = "tap_ripple_strength"
        private const val KEY_TAP_RIPPLE_DURATION = "tap_ripple_duration"
        private const val KEY_CHROMA_ENABLED = "chroma_enabled"
        private const val KEY_CHROMA_STRENGTH = "chroma_strength"
        private const val KEY_GLOSS = "gloss"
        private const val KEY_SHOW_GRID = "show_grid"
        private const val KEY_SHOW_HEATMAP = "show_heatmap"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_UNLOCK_BOUNCE = "unlock_bounce_enabled"
        private const val KEY_CHARGER_WAVE = "charger_wave_enabled"
        private const val KEY_25D_ENABLED = "scene_25d_enabled"
        private const val KEY_25D_PARALLAX = "scene_25d_parallax"
        private const val KEY_CLOCK_ENABLED = "clock_enabled"
        private const val KEY_CLOCK_Y = "clock_y_norm"
        private const val KEY_CLOCK_SCALE = "clock_scale"
        private const val KEY_CLOCK_FONT = "clock_font_style"
        private const val KEY_CLOCK_MODE = "clock_visual_mode"
        private const val KEY_APP_LANGUAGE = "app_language"
    }
}
