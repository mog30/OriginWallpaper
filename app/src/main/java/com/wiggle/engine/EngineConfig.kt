package com.wiggle.engine

enum class FpsLimitMode(val label: String, val targetFps: Int) {
    AUTO("Auto", 0),
    FPS_120("120", 120),
    FPS_90("90", 90),
    FPS_60("60", 60),
    FPS_45("45", 45),
    FPS_30("30", 30)
}

enum class AxisLock {
    FREE,
    HORIZONTAL,
    VERTICAL,
    RADIAL
}

enum class TapRippleStyle(val label: String) {
    JELLY_WAVE("Волна-желе"),
    PUDDLE("Лужа")
}

data class CanvasViewTransform(
    val zoom: Float = 1f,
    val panPxX: Float = 0f,
    val panPxY: Float = 0f,
    val rotationRad: Float = 0f
)

data class Scene25DParams(
    val enabled: Boolean = false,
    val parallaxStrength: Float = 0.55f,
    val clockEnabled: Boolean = false,
    val clockYNorm: Float = 0.24f,
    val clockScale: Float = 1.0f
)

data class PhysicsParams(
    val mass: Float = 1.0f,
    val stiffness: Float = 180f,
    val damping: Float = 7.5f,
    val wiggleStrength: Float = 1.15f,
    val squashStretch: Float = 0.35f,
    val maxDisplacement: Float = 0.38f,
    val touchRadius: Float = 0.55f,
    val gyroSensitivity: Float = 1.0f,
    val edgePinBorder: Boolean = true,
    val axisLock: AxisLock = AxisLock.FREE,
    val tapRippleEnabled: Boolean = true,
    val tapRippleStyle: TapRippleStyle = TapRippleStyle.JELLY_WAVE,
    val tapRippleRadius: Float = 0.55f,
    val tapRippleStrength: Float = 1.0f,
    val tapRippleDuration: Float = 0.36f,
    val chromaticAberrationEnabled: Boolean = true,
    val chromaticAberrationStrength: Float = 0.45f,
    val glossIntensity: Float = 0.45f,
    val showDebugGrid: Boolean = false,
    val showHeatmap: Boolean = false
)

data class EngineStats(
    val currentFps: Float = 0f,
    val isSleeping: Boolean = true,
    val activeVertexCount: Int = 0
)
