package com.wiggle.zones

import android.util.Base64
import com.wiggle.engine.AxisLock
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class BakedVertexField(val vertexCount: Int, val zoneCount: Int) {
    val weight = FloatArray(vertexCount)
    val mass = FloatArray(vertexCount) { 1f }
    val stiffness = FloatArray(vertexCount) { 180f }
    val damping = FloatArray(vertexCount) { 7.5f }
    val wiggleStrength = FloatArray(vertexCount) { 1.15f }
    val touchSensitivity = FloatArray(vertexCount) { 1.0f }
    val touchResponsePower = FloatArray(vertexCount) { 1.0f }
    val squashStretch = FloatArray(vertexCount) { 0.35f }
    val maxDisplacement = FloatArray(vertexCount) { 0.38f }
    val gyroSensitivity = FloatArray(vertexCount) { 1.0f }
    val axisLock = Array(vertexCount) { AxisLock.FREE }
    val behavior = Array(vertexCount) { ZoneBehaviorType.JELLY }
    val dominantZoneIdx = IntArray(vertexCount) { -1 }

    // Per-zone metadata for Secondary Motion (Parent-Child)
    val zoneIds = Array(zoneCount) { "" }
    val zoneParentIdx = IntArray(zoneCount) { -1 }
    val zoneParentCoupling = FloatArray(zoneCount)
    val zoneParentDelayMs = IntArray(zoneCount)
    val zoneCentroidX = FloatArray(zoneCount)
    val zoneCentroidY = FloatArray(zoneCount)
}

object ZoneMath {

    fun encodeMask(mask: ByteArray): String =
        Base64.encodeToString(mask, Base64.NO_WRAP)

    fun decodeMask(base64: String?, width: Int, height: Int): ByteArray {
        val expected = width * height
        if (base64.isNullOrEmpty()) return ByteArray(expected)
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            if (bytes.size == expected) bytes else bytes.copyOf(expected)
        } catch (_: IllegalArgumentException) {
            ByteArray(expected)
        }
    }

    /**
     * Smooths a closed hand-drawn lasso polygon using Chaikin's corner-cutting algorithm.
     */
    fun chaikinSmooth(points: List<NormPoint>, iterations: Int = 2): List<NormPoint> {
        if (points.size < 3 || iterations <= 0) return points
        var current = points
        repeat(iterations) {
            val next = ArrayList<NormPoint>(current.size * 2)
            val n = current.size
            for (i in 0 until n) {
                val p0 = current[i]
                val p1 = current[(i + 1) % n]
                next.add(
                    NormPoint(
                        x = 0.75f * p0.x + 0.25f * p1.x,
                        y = 0.75f * p0.y + 0.25f * p1.y
                    )
                )
                next.add(
                    NormPoint(
                        x = 0.25f * p0.x + 0.75f * p1.x,
                        y = 0.25f * p0.y + 0.75f * p1.y
                    )
                )
            }
            current = next
        }
        return current
    }

    /**
     * Rasterizes a smoothed polygon directly into a zone's byte mask (0 or 255).
     */
    fun rasterizePolygonIntoMask(
        polygon: List<NormPoint>,
        mask: ByteArray,
        width: Int,
        height: Int,
        value: Int = 255
    ) {
        if (polygon.size < 3) return
        val smoothed = chaikinSmooth(polygon, iterations = 2)
        val byteVal = value.coerceIn(0, 255).toByte()
        for (y in 0 until height) {
            val py = (y + 0.5f) / height.toFloat()
            val rowOffset = y * width
            for (x in 0 until width) {
                val px = (x + 0.5f) / width.toFloat()
                if (isPointInPolygon(px, py, smoothed)) {
                    mask[rowOffset + x] = byteVal
                }
            }
        }
    }

    fun paintCircleOnMask(
        mask: ByteArray,
        width: Int,
        height: Int,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        aspect: Float,
        erase: Boolean
    ) {
        val cx = normX * width
        val cy = normY * height
        val rx = radiusNorm * width
        val ry = (radiusNorm / max(0.1f, aspect)) * height
        val minX = max(0, (cx - rx - 1).toInt())
        val maxX = min(width - 1, (cx + rx + 1).toInt())
        val minY = max(0, (cy - ry - 1).toInt())
        val maxY = min(height - 1, (cy + ry + 1).toInt())

        val valueByte = if (erase) 0.toByte() else 255.toByte()
        val rSq = radiusNorm * radiusNorm

        for (y in minY..maxY) {
            val py = (y + 0.5f) / height.toFloat()
            val dy = (py - normY) * aspect
            val rowOffset = y * width
            for (x in minX..maxX) {
                val px = (x + 0.5f) / width.toFloat()
                val dx = px - normX
                if (dx * dx + dy * dy <= rSq) {
                    mask[rowOffset + x] = valueByte
                }
            }
        }
    }

    fun isPointInPolygon(px: Float, py: Float, polygon: List<NormPoint>): Boolean {
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val xi = polygon[i].x
            val yi = polygon[i].y
            val xj = polygon[j].x
            val yj = polygon[j].y
            val intersect = ((yi > py) != (yj > py)) &&
                    (px < (xj - xi) * (py - yi) / ((yj - yi) + 1e-9f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun evalFalloffCurve(tRaw: Float, zone: WiggleZone): Float {
        val t = tRaw.coerceIn(0f, 1f)
        return when (zone.falloffCurve) {
            FalloffCurve.LINEAR -> t
            FalloffCurve.SMOOTHSTEP -> t * t * (3f - 2f * t)
            FalloffCurve.EASE_IN_OUT ->
                if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) * 0.5f

            FalloffCurve.EXPONENTIAL ->
                if (t <= 0f) 0f else (t.pow(2.2f))

            FalloffCurve.CUSTOM_BEZIER -> {
                // Cubic Bezier height curve with control points (0,0), (0.33, p1Y), (0.66, p2Y), (1,1)
                val u = 1f - t
                val p1 = zone.bezierP1Y.coerceIn(0f, 1f)
                val p2 = zone.bezierP2Y.coerceIn(0f, 1f)
                (3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t).coerceIn(0f, 1f)
            }
        }
    }

    /**
     * Computes a 2-pass Chamfer Signed Distance Field on a zone mask grid.
     * Negative inside the mask, positive outside.
     */
    fun computeSignedDistanceGrid(
        insideMask: BooleanArray,
        width: Int,
        height: Int,
        aspect: Float
    ): FloatArray {
        val total = width * height
        val distOut = FloatArray(total) { 1e6f }
        val distIn = FloatArray(total) { 1e6f }

        for (i in 0 until total) {
            if (insideMask[i]) {
                distOut[i] = 0f
            } else {
                distIn[i] = 0f
            }
        }

        val stepX = 1f / max(1, width)
        val stepY = aspect / max(1, height)
        val stepDiag = hypot(stepX, stepY)

        runChamferPass(distOut, width, height, stepX, stepY, stepDiag)
        runChamferPass(distIn, width, height, stepX, stepY, stepDiag)

        val sdf = FloatArray(total)
        for (i in 0 until total) {
            sdf[i] = if (insideMask[i]) -distIn[i] else distOut[i]
        }
        return sdf
    }

    private fun runChamferPass(
        dist: FloatArray,
        w: Int,
        h: Int,
        sx: Float,
        sy: Float,
        sd: Float
    ) {
        // Forward pass
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                var d = dist[i]
                if (x > 0) d = min(d, dist[i - 1] + sx)
                if (y > 0) {
                    val up = i - w
                    d = min(d, dist[up] + sy)
                    if (x > 0) d = min(d, dist[up - 1] + sd)
                    if (x < w - 1) d = min(d, dist[up + 1] + sd)
                }
                dist[i] = d
            }
        }
        // Backward pass
        for (y in h - 1 downTo 0) {
            val row = y * w
            for (x in w - 1 downTo 0) {
                val i = row + x
                var d = dist[i]
                if (x < w - 1) d = min(d, dist[i + 1] + sx)
                if (y < h - 1) {
                    val down = i + w
                    d = min(d, dist[down] + sy)
                    if (x > 0) d = min(d, dist[down - 1] + sd)
                    if (x < w - 1) d = min(d, dist[down + 1] + sd)
                }
                dist[i] = d
            }
        }
    }

    /**
     * Bakes all user zones (sorted by Z-index, with Pin/Lock override & Pendulum gradient)
     * into per-vertex arrays ready for WigglePhysicsMesh.
     */
    fun bakeScene(
        zones: List<WiggleZone>,
        cols: Int,
        rows: Int,
        aspect: Float
    ): BakedVertexField {
        val vertexCount = (cols + 1) * (rows + 1)
        val sorted = zones.filter { it.enabled }.sortedBy { it.zIndex }
        val field = BakedVertexField(vertexCount = vertexCount, zoneCount = sorted.size)

        if (sorted.isEmpty()) {
            return field
        }

        val idToIndex = HashMap<String, Int>(sorted.size)
        sorted.forEachIndexed { idx, z ->
            idToIndex[z.id] = idx
            field.zoneIds[idx] = z.id
            field.zoneParentCoupling[idx] = z.physics.parentCoupling
            field.zoneParentDelayMs[idx] = z.physics.parentDelayMs
        }
        sorted.forEachIndexed { idx, z ->
            val pId = z.physics.parentZoneId
            field.zoneParentIdx[idx] = if (pId != null && pId != z.id) idToIndex[pId] ?: -1 else -1
        }

        val stride = cols + 1

        // Separate Pin/Lock masks from active physics zones
        val pinWeights = FloatArray(vertexCount) { 0f }
        val zoneVertexWeights = Array(sorted.size) { FloatArray(vertexCount) }

        sorted.forEachIndexed { zIdx, zone ->
            val mw = zone.maskWidth
            val mh = zone.maskHeight
            val maskBytes = decodeMask(zone.maskBase64, mw, mh)
            val inside = BooleanArray(mw * mh)
            var anyInside = false
            for (i in inside.indices) {
                if ((maskBytes[i].toInt() and 0xFF) >= 128) {
                    inside[i] = true
                    anyInside = true
                }
            }
            if (!anyInside && zone.polygonPoints.size >= 3) {
                val polyMask = ByteArray(mw * mh)
                rasterizePolygonIntoMask(zone.polygonPoints, polyMask, mw, mh)
                for (i in inside.indices) {
                    if ((polyMask[i].toInt() and 0xFF) >= 128) {
                        inside[i] = true
                        anyInside = true
                    }
                }
            }
            if (!anyInside) return@forEachIndexed

            val sdf = computeSignedDistanceGrid(inside, mw, mh, aspect)
            val feather = max(0.004f, zone.edgeFeather)

            // Find max distance from pivot inside the zone for Pendulum normalization
            var maxPivotDist = 0.08f
            if (zone.behavior == ZoneBehaviorType.PENDULUM) {
                for (y in 0 until mh) {
                    val py = (y + 0.5f) / mh.toFloat()
                    for (x in 0 until mw) {
                        if (inside[y * mw + x]) {
                            val px = (x + 0.5f) / mw.toFloat()
                            val d = hypot(px - zone.pivotX, (py - zone.pivotY) * aspect)
                            if (d > maxPivotDist) maxPivotDist = d
                        }
                    }
                }
            }

            var sumX = 0f
            var sumY = 0f
            var sumW = 0f

            for (r in 0..rows) {
                val vNorm = r.toFloat() / rows.toFloat()
                for (c in 0..cols) {
                    val uNorm = c.toFloat() / cols.toFloat()
                    val vIdx = r * stride + c

                    val signedDist = sampleBilinear(sdf, mw, mh, uNorm, vNorm)
                    val tRaw = if (zone.edgeFeather <= 0.005f) {
                        if (signedDist <= 0f) 1f else 0f
                    } else {
                        ((feather * 0.5f - signedDist) / feather).coerceIn(0f, 1f)
                    }
                    var w = evalFalloffCurve(tRaw, zone)

                    if (zone.behavior == ZoneBehaviorType.PENDULUM && w > 0.001f) {
                        val dPivot = hypot(uNorm - zone.pivotX, (vNorm - zone.pivotY) * aspect)
                        val pivotFactor = ((dPivot - 0.02f) / maxPivotDist).coerceIn(0f, 1f)
                        w *= pivotFactor * (2f - pivotFactor)
                    }

                    // Keep 1px outer screen border pinned unless user explicitly has full-bleed
                    if (r == 0 || r == rows || c == 0 || c == cols) {
                        w = 0f
                    }

                    if (zone.behavior == ZoneBehaviorType.PIN_LOCK) {
                        pinWeights[vIdx] = max(pinWeights[vIdx], w)
                    } else {
                        zoneVertexWeights[zIdx][vIdx] = w
                        if (w > 0.01f) {
                            val physX = -1f + 2f * uNorm
                            val physY = (1f - 2f * vNorm) * aspect
                            sumX += physX * w
                            sumY += physY * w
                            sumW += w
                        }
                    }
                }
            }

            if (sumW > 0.001f) {
                field.zoneCentroidX[zIdx] = sumX / sumW
                field.zoneCentroidY[zIdx] = sumY / sumW
            }
        }

        // Blend & resolve overlapping active zones by Z-index priority, then apply Pin/Lock mask
        for (vIdx in 0 until vertexCount) {
            val pinBlock = 1f - pinWeights[vIdx].coerceIn(0f, 1f)
            if (pinBlock <= 0.001f) {
                field.weight[vIdx] = 0f
                continue
            }

            var accumWeight = 0f
            var topZoneIdx = -1
            var topZoneW = 0f

            var massAcc = 0f
            var stiffAcc = 0f
            var dampAcc = 0f
            var strengthAcc = 0f
            var touchSensAcc = 0f
            var touchPowAcc = 0f
            var squashAcc = 0f
            var maxDispAcc = 0f
            var gyroAcc = 0f
            var normSum = 0f

            for (zIdx in sorted.indices) {
                val zone = sorted[zIdx]
                if (zone.behavior == ZoneBehaviorType.PIN_LOCK) continue
                val w = zoneVertexWeights[zIdx][vIdx]
                if (w <= 0.0005f) continue

                val p = zone.physics
                // Higher Z-index gently wins blend while keeping smooth overlaps
                val blendImportance = w * (1f + zIdx * 0.35f)
                massAcc += p.mass * blendImportance
                stiffAcc += p.stiffness * blendImportance
                dampAcc += p.damping * blendImportance
                strengthAcc += p.wiggleStrength * blendImportance
                touchSensAcc += p.touchSensitivity * blendImportance
                touchPowAcc += p.touchResponsePower * blendImportance
                squashAcc += p.squashStretch * blendImportance
                maxDispAcc += p.maxDisplacement * blendImportance
                gyroAcc += p.gyroSensitivity * blendImportance
                normSum += blendImportance

                accumWeight = max(accumWeight, w)
                if (w >= topZoneW) {
                    topZoneW = w
                    topZoneIdx = zIdx
                }
            }

            val finalWeight = (accumWeight * pinBlock).coerceIn(0f, 1f)
            field.weight[vIdx] = finalWeight
            field.dominantZoneIdx[vIdx] = topZoneIdx

            if (normSum > 0.0001f && topZoneIdx >= 0) {
                val inv = 1f / normSum
                field.mass[vIdx] = massAcc * inv
                field.stiffness[vIdx] = stiffAcc * inv
                field.damping[vIdx] = dampAcc * inv
                field.wiggleStrength[vIdx] = strengthAcc * inv
                field.touchSensitivity[vIdx] = touchSensAcc * inv
                field.touchResponsePower[vIdx] = touchPowAcc * inv
                field.squashStretch[vIdx] = squashAcc * inv
                field.maxDisplacement[vIdx] = maxDispAcc * inv
                field.gyroSensitivity[vIdx] = gyroAcc * inv

                val domZone = sorted[topZoneIdx]
                field.axisLock[vIdx] = domZone.physics.resolvedAxisLock()
                field.behavior[vIdx] = domZone.behavior
            }
        }

        return field
    }

    private fun sampleBilinear(grid: FloatArray, w: Int, h: Int, u: Float, v: Float): Float {
        val fx = (u * w - 0.5f).coerceIn(0f, (w - 1).toFloat())
        val fy = (v * h - 0.5f).coerceIn(0f, (h - 1).toFloat())
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val tx = fx - x0
        val ty = fy - y0

        val v00 = grid[y0 * w + x0]
        val v10 = grid[y0 * w + x1]
        val v01 = grid[y1 * w + x0]
        val v11 = grid[y1 * w + x1]

        val top = v00 + (v10 - v00) * tx
        val bottom = v01 + (v11 - v01) * tx
        return top + (bottom - top) * ty
    }
}
