package com.wiggle.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.wiggle.engine.CanvasViewTransform
import com.wiggle.zones.NormPoint
import com.wiggle.zones.WiggleZone
import com.wiggle.zones.ZoneBehaviorType
import com.wiggle.zones.ZoneMath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class EditorTool(val label: String) {
    LIVE_TEST("Живой тест"),
    LASSO("Лассо"),
    BRUSH("Кисть"),
    ERASER("Ластик"),
    ML_TAP("ML Kit"),
    PIVOT("Пивот")
}

@Composable
fun ZoneEditorOverlay(
    zones: List<WiggleZone>,
    selectedZoneId: String?,
    activeTool: EditorTool,
    brushRadiusNorm: Float,
    showHeatmap: Boolean,
    viewTransform: CanvasViewTransform,
    onViewTransformChange: (CanvasViewTransform) -> Unit,
    onUpdateZoneMask: (zoneId: String, newMaskBase64: String, clearPoly: Boolean) -> Unit,
    onLassoComplete: (zoneId: String, polygon: List<NormPoint>, maskBase64: String) -> Unit,
    onMlKitTap: (normX: Float, normY: Float) -> Unit,
    onPivotChange: (zoneId: String, pivotX: Float, pivotY: Float) -> Unit,
    onStrokeFinished: () -> Unit
) {
    if (activeTool == EditorTool.LIVE_TEST) return

    val latestZones by rememberUpdatedState(zones)
    val latestSelectedId by rememberUpdatedState(selectedZoneId)
    val latestTool by rememberUpdatedState(activeTool)
    val latestBrushRadius by rememberUpdatedState(brushRadiusNorm)
    val latestTransform by rememberUpdatedState(viewTransform)

    val latestOnViewTransformChange by rememberUpdatedState(onViewTransformChange)
    val latestOnUpdateZoneMask by rememberUpdatedState(onUpdateZoneMask)
    val latestOnLassoComplete by rememberUpdatedState(onLassoComplete)
    val latestOnMlKitTap by rememberUpdatedState(onMlKitTap)
    val latestOnPivotChange by rememberUpdatedState(onPivotChange)
    val latestOnStrokeFinished by rememberUpdatedState(onStrokeFinished)

    val liveLassoPoints = remember { mutableStateListOf<NormPoint>() }
    var brushCursorNorm by remember { mutableStateOf<NormPoint?>(null) }

    // Cache one fast 64x128 ImageBitmap per zone instead of drawing 8,192 rects per frame
    val maskBitmaps: List<Pair<WiggleZone, ImageBitmap>> = zones.filter { it.enabled }.map { zone ->
        val isSelected = zone.id == selectedZoneId
        val bmp = remember(zone.id, zone.maskBase64, zone.behavior, isSelected) {
            buildMaskImageBitmap(zone, isSelected)
        }
        zone to bmp
    }

    val gestureModifier = Modifier
        .fillMaxSize()
        .pointerInput(Unit) {
            awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val aspect = h / w

                var isTwoFinger = false
                var hasMovedOneFinger = false
                var didModifyMask = false
                var workingMask: ByteArray? = null
                var workingZoneId: String? = null
                val startPos = firstDown.position

                liveLassoPoints.clear()

                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }

                    if (pressed.isEmpty()) {
                        if (!isTwoFinger) {
                            val tool = latestTool
                            val zone = latestZones.firstOrNull { it.id == latestSelectedId }
                            val endNorm = screenToNorm(event.changes.first().position, w, h, latestTransform)

                            when (tool) {
                                EditorTool.ML_TAP -> {
                                    if (!hasMovedOneFinger) {
                                        latestOnMlKitTap(endNorm.x, endNorm.y)
                                    }
                                }

                                EditorTool.PIVOT -> {
                                    if (zone != null) {
                                        latestOnPivotChange(zone.id, endNorm.x, endNorm.y)
                                        didModifyMask = true
                                    }
                                }

                                EditorTool.BRUSH, EditorTool.ERASER -> {
                                    if (!hasMovedOneFinger && zone != null) {
                                        val mask = ZoneMath.decodeMask(
                                            zone.maskBase64,
                                            zone.maskWidth,
                                            zone.maskHeight
                                        )
                                        ZoneMath.paintCircleOnMask(
                                            mask = mask,
                                            width = zone.maskWidth,
                                            height = zone.maskHeight,
                                            normX = endNorm.x,
                                            normY = endNorm.y,
                                            radiusNorm = latestBrushRadius,
                                            aspect = aspect,
                                            erase = tool == EditorTool.ERASER
                                        )
                                        latestOnUpdateZoneMask(zone.id, ZoneMath.encodeMask(mask), true)
                                        didModifyMask = true
                                    }
                                }

                                EditorTool.LASSO -> {
                                    if (zone != null && liveLassoPoints.size >= 3) {
                                        val smoothed = ZoneMath.chaikinSmooth(
                                            liveLassoPoints.toList(),
                                            iterations = 2
                                        )
                                        val mask = ZoneMath.decodeMask(
                                            zone.maskBase64,
                                            zone.maskWidth,
                                            zone.maskHeight
                                        )
                                        ZoneMath.rasterizePolygonIntoMask(
                                            polygon = smoothed,
                                            mask = mask,
                                            width = zone.maskWidth,
                                            height = zone.maskHeight,
                                            value = 255
                                        )
                                        latestOnLassoComplete(zone.id, smoothed, ZoneMath.encodeMask(mask))
                                        didModifyMask = true
                                    }
                                }

                                EditorTool.LIVE_TEST -> Unit
                            }
                        }

                        if (didModifyMask) {
                            latestOnStrokeFinished()
                        }
                        liveLassoPoints.clear()
                        brushCursorNorm = null
                        workingMask = null
                        break
                    }

                    if (pressed.size >= 2) {
                        if (!isTwoFinger) {
                            isTwoFinger = true
                            liveLassoPoints.clear()
                            brushCursorNorm = null
                            workingMask = null
                        }

                        val zoomMul = event.calculateZoom()
                        val panDelta = event.calculatePan()
                        val rotDeltaDeg = event.calculateRotation()
                        val centroid = event.calculateCentroid(useCurrent = false)

                        if (centroid != Offset.Unspecified) {
                            val cur = latestTransform
                            val newZoom = (cur.zoom * zoomMul).coerceIn(0.45f, 6.0f)
                            val effScale = newZoom / cur.zoom
                            val dRotRad = rotDeltaDeg * (PI.toFloat() / 180f)
                            val newRot = cur.rotationRad + dRotRad

                            val centerX = w * 0.5f
                            val centerY = h * 0.5f
                            val relX = centroid.x - centerX - cur.panPxX
                            val relY = centroid.y - centerY - cur.panPxY
                            val scaledX = relX * effScale
                            val scaledY = relY * effScale
                            val c = cos(dRotRad)
                            val s = sin(dRotRad)
                            val rotRelX = scaledX * c - scaledY * s
                            val rotRelY = scaledX * s + scaledY * c

                            val newPanX = (centroid.x + panDelta.x - centerX - rotRelX)
                                .coerceIn(-w * 2.5f, w * 2.5f)
                            val newPanY = (centroid.y + panDelta.y - centerY - rotRelY)
                                .coerceIn(-h * 2.5f, h * 2.5f)

                            latestOnViewTransformChange(
                                CanvasViewTransform(
                                    zoom = newZoom,
                                    panPxX = newPanX,
                                    panPxY = newPanY,
                                    rotationRad = newRot
                                )
                            )
                        }
                        event.changes.forEach { it.consume() }
                    } else if (!isTwoFinger) {
                        val ch = pressed.first()
                        val distMoved = hypot(ch.position.x - startPos.x, ch.position.y - startPos.y)
                        if (distMoved > 10f) {
                            hasMovedOneFinger = true
                        }
                        val normPos = screenToNorm(ch.position, w, h, latestTransform)
                        val zone = latestZones.firstOrNull { it.id == latestSelectedId }
                        val tool = latestTool

                        when (tool) {
                            EditorTool.LASSO -> {
                                if (hasMovedOneFinger) {
                                    if (liveLassoPoints.isEmpty()) {
                                        liveLassoPoints.add(screenToNorm(startPos, w, h, latestTransform))
                                    }
                                    liveLassoPoints.add(normPos)
                                }
                                ch.consume()
                            }

                            EditorTool.BRUSH, EditorTool.ERASER -> {
                                brushCursorNorm = normPos
                                if (hasMovedOneFinger && zone != null) {
                                    if (workingMask == null || workingZoneId != zone.id) {
                                        workingZoneId = zone.id
                                        workingMask = ZoneMath.decodeMask(
                                            zone.maskBase64,
                                            zone.maskWidth,
                                            zone.maskHeight
                                        )
                                    }
                                    val mask = workingMask!!
                                    ZoneMath.paintCircleOnMask(
                                        mask = mask,
                                        width = zone.maskWidth,
                                        height = zone.maskHeight,
                                        normX = normPos.x,
                                        normY = normPos.y,
                                        radiusNorm = latestBrushRadius,
                                        aspect = aspect,
                                        erase = tool == EditorTool.ERASER
                                    )
                                    latestOnUpdateZoneMask(zone.id, ZoneMath.encodeMask(mask), true)
                                    didModifyMask = true
                                }
                                ch.consume()
                            }

                            EditorTool.PIVOT -> {
                                if (hasMovedOneFinger && zone != null) {
                                    latestOnPivotChange(zone.id, normPos.x, normPos.y)
                                    didModifyMask = true
                                }
                                ch.consume()
                            }

                            EditorTool.ML_TAP, EditorTool.LIVE_TEST -> Unit
                        }
                    }
                }
            }
        }

    val selectedZone = zones.firstOrNull { it.id == selectedZoneId }

    Canvas(modifier = gestureModifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val rotDeg = viewTransform.rotationRad * (180f / PI.toFloat())
        val invZoom = 1f / viewTransform.zoom.coerceAtLeast(0.4f)

        withTransform({
            translate(left = cx + viewTransform.panPxX, top = cy + viewTransform.panPxY)
            rotate(degrees = rotDeg, pivot = Offset.Zero)
            scale(scaleX = viewTransform.zoom, scaleY = viewTransform.zoom, pivot = Offset.Zero)
            translate(left = -cx, top = -cy)
        }) {
            if (!showHeatmap) {
                val dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
                maskBitmaps.forEach { (_, imgBmp) ->
                    drawImage(
                        image = imgBmp,
                        dstOffset = IntOffset.Zero,
                        dstSize = dstSize,
                        filterQuality = FilterQuality.Low
                    )
                }
            }

            if (selectedZone != null && selectedZone.behavior == ZoneBehaviorType.PENDULUM) {
                val px = selectedZone.pivotX * w
                val py = selectedZone.pivotY * h
                drawCircle(
                    color = Color(0xFFFBBF24),
                    radius = 22f * invZoom,
                    center = Offset(px, py),
                    style = Stroke(width = 4f * invZoom)
                )
                drawCircle(
                    color = Color(0xFF111827),
                    radius = 10f * invZoom,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = Color(0xFFFBBF24),
                    radius = 6f * invZoom,
                    center = Offset(px, py)
                )
            }

            if (liveLassoPoints.size >= 2) {
                val path = Path().apply {
                    moveTo(liveLassoPoints.first().x * w, liveLassoPoints.first().y * h)
                    for (i in 1 until liveLassoPoints.size) {
                        lineTo(liveLassoPoints[i].x * w, liveLassoPoints[i].y * h)
                    }
                }
                drawPath(
                    path = path,
                    color = Color.White,
                    style = Stroke(
                        width = 5f * invZoom,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(18f * invZoom, 12f * invZoom),
                            0f
                        )
                    )
                )
            }

            brushCursorNorm?.let { cur ->
                val radiusPx = brushRadiusNorm * w
                drawCircle(
                    color = if (activeTool == EditorTool.ERASER) Color(0xFFF43F5E) else Color(0xFF38BDF8),
                    radius = radiusPx,
                    center = Offset(cur.x * w, cur.y * h),
                    style = Stroke(width = 3.5f * invZoom)
                )
            }
        }
    }
}

private fun buildMaskImageBitmap(zone: WiggleZone, isSelected: Boolean): ImageBitmap {
    val mw = zone.maskWidth
    val mh = zone.maskHeight
    val mask = ZoneMath.decodeMask(zone.maskBase64, mw, mh)
    val baseColor = when (zone.behavior) {
        ZoneBehaviorType.JELLY -> Color(0xFF38BDF8)
        ZoneBehaviorType.PENDULUM -> Color(0xFFFBBF24)
        ZoneBehaviorType.PIN_LOCK -> Color(0xFFF43F5E)
        ZoneBehaviorType.WATER_RIPPLE -> Color(0xFF34D399)
    }
    val fillArgb = baseColor.copy(alpha = if (isSelected) 0.36f else 0.14f).toArgb()
    val pixels = IntArray(mw * mh)
    for (i in pixels.indices) {
        if ((mask[i].toInt() and 0xFF) >= 128) {
            pixels[i] = fillArgb
        }
    }
    val androidBmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
    androidBmp.setPixels(pixels, 0, mw, 0, 0, mw, mh)
    return androidBmp.asImageBitmap()
}

private fun screenToNorm(
    screenPos: Offset,
    w: Float,
    h: Float,
    t: CanvasViewTransform
): NormPoint {
    val cx = w * 0.5f
    val cy = h * 0.5f
    val dx = (screenPos.x - cx - t.panPxX) / t.zoom.coerceAtLeast(0.1f)
    val dy = (screenPos.y - cy - t.panPxY) / t.zoom.coerceAtLeast(0.1f)
    val c = cos(-t.rotationRad)
    val s = sin(-t.rotationRad)
    val rx = dx * c - dy * s
    val ry = dx * s + dy * c
    val nx = ((rx + cx) / w).coerceIn(0f, 1f)
    val ny = ((ry + cy) / h).coerceIn(0f, 1f)
    return NormPoint(nx, ny)
}
