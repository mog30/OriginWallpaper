package com.wiggle.engine

import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.Surface
import com.wiggle.zones.WiggleZone

class WiggleEngine(
    cols: Int = 40,
    rows: Int = 80
) {
    private val mesh = WigglePhysicsMesh(cols = cols, rows = rows)
    private val glThread = WiggleGlThread(mesh)

    init {
        glThread.start()
    }

    fun attachSurface(surface: Surface, width: Int, height: Int) {
        glThread.attachSurface(surface, width, height)
    }

    fun resizeSurface(width: Int, height: Int) {
        glThread.resizeSurface(width, height)
    }

    fun detachSurface() {
        glThread.detachSurface()
    }

    fun setPaused(paused: Boolean) {
        glThread.setPaused(paused)
    }

    fun setBitmap(bitmap: Bitmap) {
        glThread.setBitmap(bitmap)
    }

    fun set25DLayers(bgBitmap: Bitmap?, fgBitmap: Bitmap?) {
        glThread.set25DLayers(bgBitmap, fgBitmap)
    }

    fun setClockBitmap(clockBitmap: Bitmap?) {
        glThread.setClockBitmap(clockBitmap)
    }

    fun set25DParams(params: Scene25DParams) {
        glThread.set25DParams(params)
    }

    fun setViewTransform(transform: CanvasViewTransform) {
        glThread.setViewTransform(transform)
    }

    fun clearBitmap() {
        glThread.clearBitmap()
    }

    fun setZones(zones: List<WiggleZone>) {
        glThread.setZones(zones)
    }

    fun setPhysicsParams(params: PhysicsParams) {
        glThread.setPhysicsParams(params)
    }

    fun setFpsLimitMode(mode: FpsLimitMode) {
        glThread.setFpsLimitMode(mode)
    }

    fun setStatsListener(listener: ((EngineStats) -> Unit)?) {
        glThread.setStatsListener(listener)
    }

    fun onTouchEvent(event: MotionEvent): Boolean {
        onTouchRaw(event.actionMasked, event.x, event.y)
        return true
    }

    fun onTouchRaw(actionMasked: Int, x: Float, y: Float) {
        when (actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                glThread.withMeshLocked { m, w, h ->
                    m.onTouchDown(x, y, w, h)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                glThread.withMeshLocked { m, w, h ->
                    m.onTouchMove(x, y, w, h)
                }
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                glThread.withMeshLocked { m, _, _ ->
                    m.onTouchUp()
                }
            }
        }
    }

    fun onLinearAcceleration(ax: Float, ay: Float) {
        glThread.withMeshLocked { m, _, _ ->
            m.addLinearAcceleration(ax, ay)
        }
    }

    fun onRotationTilt(tiltX: Float, tiltY: Float) {
        glThread.withMeshLocked { m, _, _ ->
            m.setTiltTarget(tiltX, tiltY)
        }
        glThread.setParallaxTilt(tiltX, tiltY)
    }

    fun triggerImpulse(impulseX: Float, impulseY: Float) {
        glThread.withMeshLocked { m, _, _ ->
            m.addLinearAcceleration(impulseX, impulseY)
        }
    }

    fun wakeUp() {
        glThread.requestRender()
    }

    fun release() {
        glThread.shutdown()
    }
}
