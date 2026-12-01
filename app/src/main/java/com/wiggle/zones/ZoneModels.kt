package com.wiggle.zones

import com.wiggle.engine.AxisLock
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ZoneBehaviorType(val label: String) {
    JELLY("Желе / Squish"),
    PENDULUM("Маятник / Прядь"),
    PIN_LOCK("Заморозка (Pin)"),
    WATER_RIPPLE("Круги на воде")
}

@Serializable
enum class FalloffCurve(val label: String) {
    LINEAR("Linear"),
    SMOOTHSTEP("Smoothstep"),
    EASE_IN_OUT("Ease-In-Out"),
    EXPONENTIAL("Exponential"),
    CUSTOM_BEZIER("Bezier")
}

@Serializable
data class NormPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class ZonePhysicsParams(
    val mass: Float = 1.0f,
    val stiffness: Float = 180f,
    val damping: Float = 7.5f,
    val wiggleStrength: Float = 1.15f,
    val touchSensitivity: Float = 1.0f,
    val touchResponsePower: Float = 1.0f,
    val axisLockName: String = AxisLock.FREE.name,
    val squashStretch: Float = 0.35f,
    val maxDisplacement: Float = 0.38f,
    val gyroSensitivity: Float = 1.0f,
    val parentZoneId: String? = null,
    val parentCoupling: Float = 0.55f,
    val parentDelayMs: Int = 65
) {
    fun resolvedAxisLock(): AxisLock =
        AxisLock.entries.firstOrNull { it.name == axisLockName } ?: AxisLock.FREE
}

@Serializable
data class WiggleZone(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Зона",
    val zIndex: Int = 0,
    val enabled: Boolean = true,
    val behavior: ZoneBehaviorType = ZoneBehaviorType.JELLY,
    val polygonPoints: List<NormPoint> = emptyList(),
    val maskWidth: Int = 64,
    val maskHeight: Int = 128,
    val maskBase64: String? = null,
    val edgeFeather: Float = 0.08f,
    val falloffCurve: FalloffCurve = FalloffCurve.SMOOTHSTEP,
    val bezierP1Y: Float = 0.12f,
    val bezierP2Y: Float = 0.88f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.25f,
    val physics: ZonePhysicsParams = ZonePhysicsParams()
)

enum class ZonePreset(
    val title: String,
    val behavior: ZoneBehaviorType,
    val physics: ZonePhysicsParams
) {
    DENSE_RUBBER(
        title = "Плотная резина",
        behavior = ZoneBehaviorType.JELLY,
        physics = ZonePhysicsParams(
            mass = 0.9f,
            stiffness = 340f,
            damping = 12.0f,
            wiggleStrength = 0.85f,
            squashStretch = 0.22f,
            maxDisplacement = 0.26f
        )
    ),
    SOFT_JELLY(
        title = "Мягкое желе",
        behavior = ZoneBehaviorType.JELLY,
        physics = ZonePhysicsParams(
            mass = 1.0f,
            stiffness = 175f,
            damping = 7.0f,
            wiggleStrength = 1.20f,
            squashStretch = 0.40f,
            maxDisplacement = 0.38f
        )
    ),
    SLIME(
        title = "Слайм",
        behavior = ZoneBehaviorType.JELLY,
        physics = ZonePhysicsParams(
            mass = 1.35f,
            stiffness = 95f,
            damping = 4.2f,
            wiggleStrength = 1.55f,
            squashStretch = 0.65f,
            maxDisplacement = 0.46f
        )
    ),
    SPRINGY_HAIR(
        title = "Пружинящие волосы",
        behavior = ZoneBehaviorType.PENDULUM,
        physics = ZonePhysicsParams(
            mass = 0.75f,
            stiffness = 135f,
            damping = 4.8f,
            wiggleStrength = 1.35f,
            squashStretch = 0.12f,
            maxDisplacement = 0.42f,
            gyroSensitivity = 1.35f
        )
    ),
    WATER(
        title = "Вода",
        behavior = ZoneBehaviorType.WATER_RIPPLE,
        physics = ZonePhysicsParams(
            mass = 0.85f,
            stiffness = 145f,
            damping = 3.2f,
            wiggleStrength = 1.40f,
            squashStretch = 0.08f,
            maxDisplacement = 0.30f
        )
    )
}
