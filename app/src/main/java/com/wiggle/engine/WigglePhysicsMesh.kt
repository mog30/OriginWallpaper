package com.wiggle.engine

import com.wiggle.zones.BakedVertexField
import com.wiggle.zones.WiggleZone
import com.wiggle.zones.ZoneBehaviorType
import com.wiggle.zones.ZoneMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class WigglePhysicsMesh(
    val cols: Int = 40,
    val rows: Int = 80
) {
    companion object {
        const val FIXED_DT = 1f / 120f
        private const val MAX_SUBSTEPS = 5
        private const val VELOCITY_SLEEP_EPSILON = 0.0025f
        private const val DISPLACEMENT_SLEEP_EPSILON = 0.0008f
        private const val MAX_TRACKED_ZONES = 32
        private const val HISTORY_SLOTS = 36 // Up to ~300 ms delay at 120 Hz
        const val FLOATS_PER_VERTEX = 9 // x, y, u, v, gridCol, gridRow, deformX, deformY, weight
    }

    val vertexCount: Int = (cols + 1) * (rows + 1)
    val indexCount: Int = cols * rows * 6

    private val restX = FloatArray(vertexCount)
    private val restY = FloatArray(vertexCount)
    private val posX = FloatArray(vertexCount)
    private val posY = FloatArray(vertexCount)
    private val velX = FloatArray(vertexCount)
    private val velY = FloatArray(vertexCount)
    private val forceX = FloatArray(vertexCount)
    private val forceY = FloatArray(vertexCount)
    private val uvX = FloatArray(vertexCount)
    private val uvY = FloatArray(vertexCount)

    // Baked per-vertex zone parameters (0 allocations in physics loop)
    private var bakedField = BakedVertexField(vertexCount, 0)
    private var currentZones: List<WiggleZone> = emptyList()

    // Ring buffer for Parent-Child secondary motion
    private val zoneHistoryX = Array(MAX_TRACKED_ZONES) { FloatArray(HISTORY_SLOTS) }
    private val zoneHistoryY = Array(MAX_TRACKED_ZONES) { FloatArray(HISTORY_SLOTS) }
    private val zoneSumDx = FloatArray(MAX_TRACKED_ZONES)
    private val zoneSumDy = FloatArray(MAX_TRACKED_ZONES)
    private val zoneSumW = FloatArray(MAX_TRACKED_ZONES)
    private var historyHead = 0

    val interleavedVertices = FloatArray(vertexCount * FLOATS_PER_VERTEX)
    val indices = ShortArray(indexCount)

    private var aspect: Float = 2.0f
    private var bitmapAspect: Float = 1.0f
    private var accumulator: Float = 0f

    // Touch state in physics isotropic space
    private var isTouching = false
    private var touchX = 0f
    private var touchY = 0f
    private var prevTouchX = 0f
    private var prevTouchY = 0f
    private var touchDragVelX = 0f
    private var touchDragVelY = 0f
    private var totalDragDist = 0f
    private var holdTime = 0f
    private var pendingTapDownPoke = false
    private var pendingSnapImpulse = false
    private var pendingTapReleaseRipple = false

    // Propagating tap ripple wave state
    private var rippleActive = false
    private var rippleTimer = 0f
    private var rippleCenterX = 0f
    private var rippleCenterY = 0f
    private var rippleDirX = 1f
    private var rippleDirY = 0f

    // Sensor impulses
    private var pendingAccelX = 0f
    private var pendingAccelY = 0f
    private var tiltTargetX = 0f
    private var tiltTargetY = 0f

    var isSettled: Boolean = true
        private set

    var activeVertices: Int = 0
        private set

    init {
        buildIndices()
        rebuildGrid(viewWidth = 1080, viewHeight = 2200, imageWidth = 1080, imageHeight = 2200, edgePinBorder = true)
    }

    private fun buildIndices() {
        var ptr = 0
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val topLeft = (r * stride + c).toShort()
                val topRight = (topLeft + 1).toShort()
                val bottomLeft = ((r + 1) * stride + c).toShort()
                val bottomRight = (bottomLeft + 1).toShort()

                indices[ptr++] = topLeft
                indices[ptr++] = bottomLeft
                indices[ptr++] = topRight

                indices[ptr++] = topRight
                indices[ptr++] = bottomLeft
                indices[ptr++] = bottomRight
            }
        }
    }

    fun setZones(zones: List<WiggleZone>) {
        currentZones = zones
        rebakeZones()
        packInterleavedBuffer()
        isSettled = false
    }

    private fun rebakeZones() {
        bakedField = ZoneMath.bakeScene(currentZones, cols, rows, aspect)
        var active = 0
        for (i in 0 until vertexCount) {
            if (bakedField.weight[i] > 0.001f) active++
        }
        activeVertices = active
        for (z in 0 until MAX_TRACKED_ZONES) {
            zoneHistoryX[z].fill(0f)
            zoneHistoryY[z].fill(0f)
        }
        historyHead = 0
    }

    fun rebuildGrid(
        viewWidth: Int,
        viewHeight: Int,
        imageWidth: Int,
        imageHeight: Int,
        edgePinBorder: Boolean
    ) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        aspect = viewHeight.toFloat() / viewWidth.toFloat()
        bitmapAspect = if (imageWidth > 0 && imageHeight > 0) {
            imageHeight.toFloat() / imageWidth.toFloat()
        } else {
            aspect
        }

        val uScale: Float
        val vScale: Float
        if (bitmapAspect > aspect) {
            uScale = 1f
            vScale = aspect / bitmapAspect
        } else {
            uScale = bitmapAspect / aspect
            vScale = 1f
        }
        val uOffset = (1f - uScale) * 0.5f
        val vOffset = (1f - vScale) * 0.5f

        val stride = cols + 1
        for (r in 0..rows) {
            val vNorm = r.toFloat() / rows.toFloat()
            val y = (1f - 2f * vNorm) * aspect
            val uvV = vOffset + vNorm * vScale

            for (c in 0..cols) {
                val uNorm = c.toFloat() / cols.toFloat()
                val x = -1f + 2f * uNorm
                val uvU = uOffset + uNorm * uScale

                val idx = r * stride + c
                restX[idx] = x
                restY[idx] = y
                posX[idx] = x
                posY[idx] = y
                velX[idx] = 0f
                velY[idx] = 0f
                uvX[idx] = uvU
                uvY[idx] = uvV
            }
        }
        rebakeZones()
        isSettled = true
        packInterleavedBuffer()
    }

    fun onTouchDown(px: Float, py: Float, viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val x = (px / viewWidth) * 2f - 1f
        val y = (1f - 2f * (py / viewHeight)) * aspect
        isTouching = true
        touchX = x
        touchY = y
        prevTouchX = x
        prevTouchY = y
        touchDragVelX = 0f
        touchDragVelY = 0f
        totalDragDist = 0f
        holdTime = 0f
        pendingTapDownPoke = true
        isSettled = false
    }

    fun onTouchMove(px: Float, py: Float, viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val x = (px / viewWidth) * 2f - 1f
        val y = (1f - 2f * (py / viewHeight)) * aspect
        if (!isTouching) {
            onTouchDown(px, py, viewWidth, viewHeight)
            return
        }
        prevTouchX = touchX
        prevTouchY = touchY
        touchX = x
        touchY = y
        val dx = touchX - prevTouchX
        val dy = touchY - prevTouchY
        totalDragDist += hypot(dx, dy)
        touchDragVelX = touchDragVelX * 0.45f + dx * 60f * 0.55f
        touchDragVelY = touchDragVelY * 0.45f + dy * 60f * 0.55f
        isSettled = false
    }

    fun onTouchUp() {
        if (isTouching) {
            isTouching = false
            pendingSnapImpulse = true
            if (totalDragDist < 0.14f) {
                pendingTapReleaseRipple = true
            }
            isSettled = false
        }
    }

    fun addLinearAcceleration(ax: Float, ay: Float) {
        val cx = ax.coerceIn(-45f, 45f)
        val cy = ay.coerceIn(-45f, 45f)
        pendingAccelX += cx
        pendingAccelY += cy
        if (cx * cx + cy * cy > 0.04f) {
            isSettled = false
        }
    }

    fun setTiltTarget(tx: Float, ty: Float) {
        val clampedX = tx.coerceIn(-0.18f, 0.18f)
        val clampedY = ty.coerceIn(-0.18f, 0.18f)
        if (abs(clampedX - tiltTargetX) > 0.001f ||
            abs(clampedY - tiltTargetY) > 0.001f
        ) {
            tiltTargetX = clampedX
            tiltTargetY = clampedY
            isSettled = false
        }
    }

    fun wakeUp() {
        isSettled = false
    }

    fun stepFrame(frameDtSeconds: Float, params: PhysicsParams): Boolean {
        if (activeVertices == 0) {
            isSettled = true
            return false
        }

        if (isSettled &&
            !isTouching &&
            !pendingSnapImpulse &&
            !pendingTapDownPoke &&
            !pendingTapReleaseRipple &&
            !rippleActive
        ) {
            return false
        }

        val clampedFrameDt = frameDtSeconds.coerceIn(0f, 0.05f)
        accumulator += clampedFrameDt

        var substeps = 0
        while (accumulator >= FIXED_DT && substeps < MAX_SUBSTEPS) {
            stepFixed(FIXED_DT, params)
            accumulator -= FIXED_DT
            substeps++
        }

        if (substeps == MAX_SUBSTEPS) {
            accumulator = 0f
        }

        pendingAccelX *= 0.25f
        pendingAccelY *= 0.25f
        touchDragVelX *= 0.85f
        touchDragVelY *= 0.85f

        packInterleavedBuffer()
        return true
    }

    private fun stepFixed(dt: Float, params: PhysicsParams) {
        val field = bakedField
        val stride = cols + 1
        val radius = max(0.08f, params.touchRadius)
        val radiusSq = radius * radius

        if (isTouching) {
            holdTime += dt
        }

        if (pendingTapReleaseRipple) {
            pendingTapReleaseRipple = false
            if (params.tapRippleEnabled) {
                rippleActive = true
                rippleTimer = 0f
                rippleCenterX = touchX
                rippleCenterY = touchY
                val sideSign = if (Random.nextBoolean()) 1f else -1f
                val randomOffset = (Random.nextFloat() - 0.5f) * (PI.toFloat() * 0.75f)
                val angle = (if (sideSign > 0f) 0f else PI.toFloat()) + randomOffset
                rippleDirX = cos(angle)
                rippleDirY = sin(angle)
            }
        }

        if (!params.tapRippleEnabled) {
            rippleActive = false
        }

        val rippleDuration = params.tapRippleDuration.coerceIn(0.12f, 1.2f)
        val rippleMaxRadius = params.tapRippleRadius.coerceIn(0.12f, 1.4f)
        val rippleRadiusSq = rippleMaxRadius * rippleMaxRadius
        var waveFront = 0f
        var waveEnvelope = 0f
        var waveBandWidth = 0.12f
        var wavePhaseOsc = 1f

        if (rippleActive) {
            rippleTimer += dt
            if (rippleTimer >= rippleDuration) {
                rippleActive = false
            } else {
                val progress = (rippleTimer / rippleDuration).coerceIn(0f, 1f)
                waveFront = progress * rippleMaxRadius
                waveEnvelope = (1f - progress) * (1f - progress)
                waveBandWidth = if (params.tapRippleStyle == TapRippleStyle.JELLY_WAVE) {
                    rippleMaxRadius * 0.46f
                } else {
                    rippleMaxRadius * 0.30f
                }
                wavePhaseOsc = cos(progress * PI.toFloat() * 2.1f)
            }
        }

        for (i in 0 until vertexCount) {
            forceX[i] = 0f
            forceY[i] = 0f
        }

        val trackedZoneCount = min(field.zoneCount, MAX_TRACKED_ZONES)

        for (r in 0..rows) {
            for (c in 0..cols) {
                val i = r * stride + c
                val w = field.weight[i]
                if (w <= 0.0001f) continue

                val px = posX[i]
                val py = posY[i]
                val rx = restX[i]
                val ry = restY[i]

                val homeK = field.stiffness[i]
                val structuralK = homeK * 0.42f
                val shearK = homeK * 0.18f
                val squashK = field.squashStretch[i] * homeK * 0.35f
                val zoneStrength = field.wiggleStrength[i]
                val zoneGyro = field.gyroSensitivity[i]
                val zoneTouchSens = field.touchSensitivity[i]
                val zoneTouchPow = field.touchResponsePower[i]
                val zoneBehavior = field.behavior[i]

                // Optional Secondary Motion offset from Parent zone
                var parentOffsetX = 0f
                var parentOffsetY = 0f
                val zIdx = field.dominantZoneIdx[i]
                if (zIdx in 0 until trackedZoneCount) {
                    val pIdx = field.zoneParentIdx[zIdx]
                    if (pIdx in 0 until trackedZoneCount) {
                        val delaySlots = (field.zoneParentDelayMs[zIdx] / 8.333f)
                            .roundToInt()
                            .coerceIn(0, HISTORY_SLOTS - 1)
                        val slot = (historyHead - delaySlots + HISTORY_SLOTS) % HISTORY_SLOTS
                        val coupling = field.zoneParentCoupling[zIdx]
                        parentOffsetX = zoneHistoryX[pIdx][slot] * coupling
                        parentOffsetY = zoneHistoryY[pIdx][slot] * coupling
                    }
                }

                // 1. Anchor spring (with gyro tilt + parent-child secondary motion)
                val targetX = rx + tiltTargetX * w * zoneGyro + parentOffsetX * w
                val targetY = ry + tiltTargetY * w * zoneGyro + parentOffsetY * w
                var fx = (targetX - px) * homeK
                var fy = (targetY - py) * homeK

                // 2. Structural springs (4-neighbors)
                if (c > 0) {
                    val nb = i - 1
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * structuralK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * structuralK
                }
                if (c < cols) {
                    val nb = i + 1
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * structuralK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * structuralK
                }
                if (r > 0) {
                    val nb = i - stride
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * structuralK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * structuralK
                }
                if (r < rows) {
                    val nb = i + stride
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * structuralK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * structuralK
                }

                // 3. Diagonal shear springs
                if (c > 0 && r > 0) {
                    val nb = i - stride - 1
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * shearK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * shearK
                }
                if (c < cols && r > 0) {
                    val nb = i - stride + 1
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * shearK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * shearK
                }
                if (c > 0 && r < rows) {
                    val nb = i + stride - 1
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * shearK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * shearK
                }
                if (c < cols && r < rows) {
                    val nb = i + stride + 1
                    fx += ((posX[nb] - px) - (restX[nb] - rx)) * shearK
                    fy += ((posY[nb] - py) - (restY[nb] - ry)) * shearK
                }

                // 4. Volume preservation (Squash & Stretch)
                if (field.squashStretch[i] > 0.001f && c in 1 until cols && r in 1 until rows) {
                    val spanX = (posX[i + 1] - posX[i - 1]) - (restX[i + 1] - restX[i - 1])
                    val spanY = (posY[i - stride] - posY[i + stride]) - (restY[i - stride] - restY[i + stride])
                    val centerOffsetX = px - rx
                    val centerOffsetY = py - ry
                    fx -= spanY * centerOffsetX * squashK
                    fy -= spanX * centerOffsetY * squashK
                }

                // 5. Tap-down poke
                if (pendingTapDownPoke && (params.tapRippleEnabled || zoneBehavior == ZoneBehaviorType.WATER_RIPPLE)) {
                    val dxT = rx - touchX
                    val dyT = ry - touchY
                    val distSq = dxT * dxT + dyT * dyT
                    if (distSq < rippleRadiusSq && distSq > 1e-6f) {
                        val dist = sqrt(distSq)
                        val t = dist / rippleMaxRadius
                        val ring = sin(t * PI.toFloat())
                        val kick = -1.45f * ring * w * params.tapRippleStrength * zoneStrength * zoneTouchSens
                        val invD = 1f / dist
                        velX[i] += dxT * invD * kick
                        velY[i] += dyT * invD * kick
                    }
                }

                // 6. Touch drag / Water Ripple hold
                if (isTouching) {
                    val dxT = rx - touchX
                    val dyT = ry - touchY
                    val distSq = dxT * dxT + dyT * dyT
                    if (distSq < radiusSq) {
                        val dist = sqrt(distSq)
                        val tNorm = (1f - (dist / radius)).coerceIn(0f, 1f)
                        val shaped = tNorm.pow(zoneTouchPow.coerceIn(0.35f, 2.8f))
                        val falloff = shaped * shaped * (3f - 2f * shaped) * w * zoneStrength * zoneTouchSens

                        if (zoneBehavior == ZoneBehaviorType.WATER_RIPPLE && dist > 0.001f) {
                            val invD = 1f / dist
                            val rippleOsc = sin(dist * 24f - holdTime * 16f) * 42f * falloff
                            fx += dxT * invD * rippleOsc
                            fy += dyT * invD * rippleOsc
                        } else {
                            fx += touchDragVelX * falloff * 18f
                            fy += touchDragVelY * falloff * 18f

                            if (dist > 0.001f) {
                                val invD = 1f / dist
                                val pulse = min(1f, 0.35f + holdTime * 4f) * 28f * falloff
                                fx += dxT * invD * pulse
                                fy += dyT * invD * pulse
                            }
                        }
                    }
                } else if (pendingSnapImpulse) {
                    val dxT = px - touchX
                    val dyT = py - touchY
                    val distSq = dxT * dxT + dyT * dyT
                    if (distSq < radiusSq) {
                        val dist = sqrt(distSq)
                        val t = 1f - (dist / radius)
                        val falloff = t * t * w * zoneStrength * zoneTouchSens
                        velX[i] -= (px - rx) * 4.5f * falloff
                        velY[i] -= (py - ry) * 4.5f * falloff
                    }
                }

                // 7. Tap ripple wave (Jelly Wave vs Puddle, or forced Puddle on WATER_RIPPLE zones)
                if (rippleActive) {
                    val dxW = rx - rippleCenterX
                    val dyW = ry - rippleCenterY
                    val distSqW = dxW * dxW + dyW * dyW
                    if (distSqW < rippleRadiusSq) {
                        val distW = sqrt(distSqW)
                        val bandDist = distW - waveFront
                        if (abs(bandDist) < waveBandWidth) {
                            val shape = cos((bandDist / waveBandWidth) * (PI.toFloat() * 0.5f))
                            val effectiveStyle = if (zoneBehavior == ZoneBehaviorType.WATER_RIPPLE) {
                                TapRippleStyle.PUDDLE
                            } else {
                                params.tapRippleStyle
                            }
                            when (effectiveStyle) {
                                TapRippleStyle.JELLY_WAVE -> {
                                    val waveForce = shape *
                                            wavePhaseOsc *
                                            waveEnvelope *
                                            params.tapRippleStrength *
                                            zoneStrength *
                                            zoneTouchSens *
                                            w *
                                            170f
                                    fx += rippleDirX * waveForce
                                    fy += rippleDirY * waveForce
                                }

                                TapRippleStyle.PUDDLE -> {
                                    if (distW > 1e-4f) {
                                        val waveForce = shape *
                                                waveEnvelope *
                                                params.tapRippleStrength *
                                                zoneStrength *
                                                zoneTouchSens *
                                                w *
                                                145f
                                        val invD = 1f / distW
                                        fx += dxW * invD * waveForce
                                        fy += dyW * invD * waveForce
                                    }
                                }
                            }
                        }
                    }
                }

                // 8. Shake / linear acceleration impulse
                fx += pendingAccelX * zoneGyro * zoneStrength * w * 3.8f
                fy += pendingAccelY * zoneGyro * zoneStrength * w * 3.8f

                forceX[i] = fx
                forceY[i] = fy
            }
        }

        pendingTapDownPoke = false
        pendingSnapImpulse = false

        var maxVelSq = 0f
        var maxDispSq = 0f

        for (z in 0 until trackedZoneCount) {
            zoneSumDx[z] = 0f
            zoneSumDy[z] = 0f
            zoneSumW[z] = 0f
        }

        for (i in 0 until vertexCount) {
            val w = field.weight[i]
            if (w <= 0.0001f) {
                posX[i] = restX[i]
                posY[i] = restY[i]
                velX[i] = 0f
                velY[i] = 0f
                continue
            }

            val invMass = 1f / max(0.2f, field.mass[i])
            val dampingMul = exp(-field.damping[i] * dt)
            val maxDisp = max(0.02f, field.maxDisplacement[i])

            var vx = (velX[i] + forceX[i] * invMass * dt) * dampingMul
            var vy = (velY[i] + forceY[i] * invMass * dt) * dampingMul

            var nx = posX[i] + vx * dt
            var ny = posY[i] + vy * dt

            var dx = nx - restX[i]
            var dy = ny - restY[i]

            when (field.axisLock[i]) {
                AxisLock.FREE -> Unit
                AxisLock.HORIZONTAL -> {
                    dy = 0f
                    ny = restY[i]
                    vy = 0f
                }

                AxisLock.VERTICAL -> {
                    dx = 0f
                    nx = restX[i]
                    vx = 0f
                }

                AxisLock.RADIAL -> {
                    val rx = restX[i]
                    val ry = restY[i]
                    val rLen = hypot(rx, ry)
                    if (rLen > 0.001f) {
                        val ux = rx / rLen
                        val uy = ry / rLen
                        val projD = dx * ux + dy * uy
                        dx = projD * ux
                        dy = projD * uy
                        nx = rx + dx
                        ny = ry + dy
                        val projV = vx * ux + vy * uy
                        vx = projV * ux
                        vy = projV * uy
                    }
                }
            }

            val dispSq = dx * dx + dy * dy
            val maxAllowed = maxDisp * w
            if (dispSq > maxAllowed * maxAllowed && dispSq > 1e-8f) {
                val disp = sqrt(dispSq)
                val scale = maxAllowed / disp
                dx *= scale
                dy *= scale
                nx = restX[i] + dx
                ny = restY[i] + dy
                vx *= 0.6f
                vy *= 0.6f
            }

            posX[i] = nx
            posY[i] = ny
            velX[i] = vx
            velY[i] = vy

            val zIdx = field.dominantZoneIdx[i]
            if (zIdx in 0 until trackedZoneCount) {
                zoneSumDx[zIdx] += dx * w
                zoneSumDy[zIdx] += dy * w
                zoneSumW[zIdx] += w
            }

            val vSq = vx * vx + vy * vy
            if (vSq > maxVelSq) maxVelSq = vSq
            val dSq = dx * dx + dy * dy
            if (dSq > maxDispSq) maxDispSq = dSq
        }

        // Record zone average displacement into secondary-motion ring buffer
        if (trackedZoneCount > 0) {
            historyHead = (historyHead + 1) % HISTORY_SLOTS
            for (z in 0 until trackedZoneCount) {
                val sw = zoneSumW[z]
                if (sw > 0.001f) {
                    zoneHistoryX[z][historyHead] = zoneSumDx[z] / sw
                    zoneHistoryY[z][historyHead] = zoneSumDy[z] / sw
                } else {
                    zoneHistoryX[z][historyHead] = 0f
                    zoneHistoryY[z][historyHead] = 0f
                }
            }
        }

        val tiltActive = tiltTargetX * tiltTargetX + tiltTargetY * tiltTargetY > 1e-6f
        if (!isTouching &&
            !rippleActive &&
            !tiltActive &&
            maxVelSq < VELOCITY_SLEEP_EPSILON * VELOCITY_SLEEP_EPSILON &&
            maxDispSq < DISPLACEMENT_SLEEP_EPSILON * DISPLACEMENT_SLEEP_EPSILON
        ) {
            for (i in 0 until vertexCount) {
                posX[i] = restX[i]
                posY[i] = restY[i]
                velX[i] = 0f
                velY[i] = 0f
            }
            isSettled = true
        } else {
            isSettled = false
        }
    }

    private fun packInterleavedBuffer() {
        val invAspect = 1f / max(0.01f, aspect)
        val stride = cols + 1
        var ptr = 0
        for (r in 0..rows) {
            val rowF = r.toFloat()
            for (c in 0..cols) {
                val i = r * stride + c
                val ndcX = posX[i]
                val ndcY = posY[i] * invAspect
                val dx = posX[i] - restX[i]
                val dy = posY[i] - restY[i]

                interleavedVertices[ptr++] = ndcX
                interleavedVertices[ptr++] = ndcY
                interleavedVertices[ptr++] = uvX[i]
                interleavedVertices[ptr++] = uvY[i]
                interleavedVertices[ptr++] = c.toFloat()
                interleavedVertices[ptr++] = rowF
                interleavedVertices[ptr++] = dx
                interleavedVertices[ptr++] = dy
                interleavedVertices[ptr++] = bakedField.weight[i]
            }
        }
    }
}
