package com.wiggle.engine

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Build
import android.view.Surface
import com.wiggle.zones.WiggleZone
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.locks.LockSupport
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max

internal class WiggleGlThread(
    private val mesh: WigglePhysicsMesh
) : Thread("WiggleGLThread") {

    private val stateLock = ReentrantLock()
    private val wakeCondition = stateLock.newCondition()

    private var shouldExit = false
    private var paused = false
    private var dirty = true

    private var pendingSurface: Surface? = null
    private var surfaceChanged = false
    private var surfaceDestroyed = false
    private var viewWidth = 0
    private var viewHeight = 0

    private var params = PhysicsParams()
    private var fpsLimitMode = FpsLimitMode.AUTO
    private var fpsChanged = false
    private var viewTransform = CanvasViewTransform()
    private var scene25D = Scene25DParams()
    private var parallaxTiltX = 0f
    private var parallaxTiltY = 0f

    private var pendingZones: List<WiggleZone>? = null
    private var zonesDirty = false

    private var pendingBitmap: Bitmap? = null
    private var bitmapDirty = false
    private var clearTexturePending = false
    private var hasUploadedTexture = false

    private var pendingBgBitmap: Bitmap? = null
    private var pendingFgBitmap: Bitmap? = null
    private var layers25DDirty = false
    private var has25DLayers = false

    private var pendingClockBitmap: Bitmap? = null
    private var clockBitmapDirty = false
    private var hasClockTexture = false
    private var clockAspect = 0.51f

    private var imageWidth = 1080
    private var imageHeight = 2200

    private var statsListener: ((EngineStats) -> Unit)? = null

    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(mesh.interleavedVertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val indexBuffer: ShortBuffer = ByteBuffer
        .allocateDirect(mesh.indices.size * 2)
        .order(ByteOrder.nativeOrder())
        .asShortBuffer()
        .apply {
            put(mesh.indices)
            position(0)
        }

    private val quadArray = FloatArray(4 * WigglePhysicsMesh.FLOATS_PER_VERTEX)
    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(quadArray.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglConfig: EGLConfig? = null
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var activeSurface: Surface? = null

    private val shaderProgram = WiggleShaderProgram()
    private var vaoId = 0
    private var vboId = 0
    private var eboId = 0
    private var quadVaoId = 0
    private var quadVboId = 0
    private var textureId = 0
    private var bgTextureId = 0
    private var fgTextureId = 0
    private var clockTextureId = 0
    private var glInitialized = false

    fun attachSurface(surface: Surface, width: Int, height: Int) {
        stateLock.withLock {
            pendingSurface = surface
            viewWidth = width
            viewHeight = height
            surfaceChanged = true
            surfaceDestroyed = false
            fpsChanged = true
            dirty = true
            mesh.rebuildGrid(width, height, imageWidth, imageHeight, params.edgePinBorder)
            mesh.wakeUp()
            wakeCondition.signalAll()
        }
    }

    fun resizeSurface(width: Int, height: Int) {
        stateLock.withLock {
            if (width > 0 && height > 0) {
                viewWidth = width
                viewHeight = height
                surfaceChanged = true
                dirty = true
                mesh.rebuildGrid(width, height, imageWidth, imageHeight, params.edgePinBorder)
                mesh.wakeUp()
                wakeCondition.signalAll()
            }
        }
    }

    fun detachSurface() {
        stateLock.withLock {
            pendingSurface = null
            surfaceDestroyed = true
            wakeCondition.signalAll()
        }
    }

    fun setPaused(isPaused: Boolean) {
        stateLock.withLock {
            paused = isPaused
            if (!isPaused) {
                dirty = true
                mesh.wakeUp()
            }
            wakeCondition.signalAll()
        }
    }

    fun setBitmap(bitmap: Bitmap) {
        stateLock.withLock {
            pendingBitmap = bitmap
            bitmapDirty = true
            clearTexturePending = false
            imageWidth = bitmap.width
            imageHeight = bitmap.height
            if (viewWidth > 0 && viewHeight > 0) {
                mesh.rebuildGrid(viewWidth, viewHeight, imageWidth, imageHeight, params.edgePinBorder)
            }
            dirty = true
            mesh.wakeUp()
            wakeCondition.signalAll()
        }
    }

    fun set25DLayers(bgBitmap: Bitmap?, fgBitmap: Bitmap?) {
        stateLock.withLock {
            pendingBgBitmap = bgBitmap
            pendingFgBitmap = fgBitmap
            layers25DDirty = true
            dirty = true
            mesh.wakeUp()
            wakeCondition.signalAll()
        }
    }

    fun setClockBitmap(clockBitmap: Bitmap?) {
        stateLock.withLock {
            pendingClockBitmap = clockBitmap
            clockBitmapDirty = true
            if (clockBitmap != null && clockBitmap.width > 0) {
                clockAspect = clockBitmap.height.toFloat() / clockBitmap.width.toFloat()
            }
            dirty = true
            wakeCondition.signalAll()
        }
    }

    fun set25DParams(newParams: Scene25DParams) {
        stateLock.withLock {
            scene25D = newParams
            dirty = true
            wakeCondition.signalAll()
        }
    }

    fun setViewTransform(transform: CanvasViewTransform) {
        stateLock.withLock {
            viewTransform = transform
            dirty = true
            wakeCondition.signalAll()
        }
    }

    fun setParallaxTilt(tx: Float, ty: Float) {
        stateLock.withLock {
            parallaxTiltX = tx.coerceIn(-0.18f, 0.18f)
            parallaxTiltY = ty.coerceIn(-0.18f, 0.18f)
            if (scene25D.enabled) {
                dirty = true
                wakeCondition.signalAll()
            }
        }
    }

    fun clearBitmap() {
        stateLock.withLock {
            pendingBitmap = null
            pendingBgBitmap = null
            pendingFgBitmap = null
            bitmapDirty = false
            layers25DDirty = false
            clearTexturePending = true
            dirty = true
            wakeCondition.signalAll()
        }
    }

    fun setZones(zones: List<WiggleZone>) {
        stateLock.withLock {
            pendingZones = zones
            zonesDirty = true
            dirty = true
            mesh.wakeUp()
            wakeCondition.signalAll()
        }
    }

    fun setPhysicsParams(newParams: PhysicsParams) {
        stateLock.withLock {
            params = newParams
            dirty = true
            mesh.wakeUp()
            wakeCondition.signalAll()
        }
    }

    fun setFpsLimitMode(mode: FpsLimitMode) {
        stateLock.withLock {
            if (fpsLimitMode != mode) {
                fpsLimitMode = mode
                fpsChanged = true
                dirty = true
                wakeCondition.signalAll()
            }
        }
    }

    fun setStatsListener(listener: ((EngineStats) -> Unit)?) {
        stateLock.withLock {
            statsListener = listener
        }
    }

    fun withMeshLocked(block: (WigglePhysicsMesh, Int, Int) -> Unit) {
        stateLock.withLock {
            block(mesh, viewWidth, viewHeight)
            dirty = true
            wakeCondition.signalAll()
        }
    }

    fun requestRender() {
        stateLock.withLock {
            dirty = true
            mesh.wakeUp()
            wakeCondition.signalAll()
        }
    }

    fun shutdown() {
        stateLock.withLock {
            shouldExit = true
            wakeCondition.signalAll()
        }
        try {
            join(1500)
        } catch (_: InterruptedException) {
            currentThread().interrupt()
        }
    }

    override fun run() {
        var lastStepTimeNs = System.nanoTime()
        var wasSleeping = true
        var fpsWindowStartNs = System.nanoTime()
        var framesInWindow = 0
        var measuredFps = 0f

        try {
            while (true) {
                var localParams: PhysicsParams
                var localFpsMode: FpsLimitMode
                var localViewTransform: CanvasViewTransform
                var local25D: Scene25DParams
                var localTiltX: Float
                var localTiltY: Float
                var localZonesToBake: List<WiggleZone>? = null
                var localBitmapToUpload: Bitmap? = null
                var localBgToUpload: Bitmap? = null
                var localFgToUpload: Bitmap? = null
                var localLayersChanged = false
                var localClockToUpload: Bitmap? = null
                var localClockChanged = false
                var shouldClearTexture = false
                var localWidth: Int
                var localHeight: Int
                var needsSurfaceSwap = false
                var needsSurfaceDestroy = false
                var newSurface: Surface? = null
                var applyRate = false
                var listener: ((EngineStats) -> Unit)?

                stateLock.withLock {
                    while (!shouldExit) {
                        val hasSurface = (pendingSurface != null || eglSurface != EGL14.EGL_NO_SURFACE)
                        val canDraw = !paused && hasSurface && !surfaceDestroyed
                        val needsWork = dirty || !mesh.isSettled || surfaceChanged || zonesDirty ||
                                bitmapDirty || layers25DDirty || clockBitmapDirty || clearTexturePending

                        if (canDraw && needsWork) {
                            break
                        }

                        if (surfaceDestroyed && eglSurface != EGL14.EGL_NO_SURFACE) {
                            break
                        }

                        if (!wasSleeping) {
                            wasSleeping = true
                            measuredFps = 0f
                            statsListener?.invoke(
                                EngineStats(
                                    currentFps = 0f,
                                    isSleeping = true,
                                    activeVertexCount = mesh.activeVertices
                                )
                            )
                        }
                        wakeCondition.await()
                    }

                    if (shouldExit) return

                    if (surfaceDestroyed) {
                        needsSurfaceDestroy = true
                        surfaceDestroyed = false
                    }

                    if (surfaceChanged) {
                        newSurface = pendingSurface
                        needsSurfaceSwap = true
                        surfaceChanged = false
                    }

                    if (fpsChanged) {
                        applyRate = true
                        fpsChanged = false
                    }

                    if (clearTexturePending) {
                        shouldClearTexture = true
                        clearTexturePending = false
                    }

                    if (zonesDirty) {
                        localZonesToBake = pendingZones
                        zonesDirty = false
                    }

                    if (bitmapDirty) {
                        localBitmapToUpload = pendingBitmap
                        bitmapDirty = false
                    }

                    if (layers25DDirty) {
                        localBgToUpload = pendingBgBitmap
                        localFgToUpload = pendingFgBitmap
                        localLayersChanged = true
                        layers25DDirty = false
                    }

                    if (clockBitmapDirty) {
                        localClockToUpload = pendingClockBitmap
                        localClockChanged = true
                        clockBitmapDirty = false
                    }

                    localWidth = viewWidth
                    localHeight = viewHeight
                    localParams = params
                    localFpsMode = fpsLimitMode
                    localViewTransform = viewTransform
                    local25D = scene25D
                    localTiltX = parallaxTiltX
                    localTiltY = parallaxTiltY
                    listener = statsListener
                }

                // Bake zones & step physics cleanly on GL thread without blocking UI thread
                if (localZonesToBake != null) {
                    stateLock.withLock {
                        mesh.setZones(localZonesToBake!!)
                    }
                }

                stateLock.withLock {
                    val nowNs = System.nanoTime()
                    val frameDt = if (wasSleeping) {
                        WigglePhysicsMesh.FIXED_DT
                    } else {
                        ((nowNs - lastStepTimeNs) / 1_000_000_000f)
                    }
                    lastStepTimeNs = nowNs
                    wasSleeping = false

                    val stepped = mesh.stepFrame(frameDt, localParams)
                    dirty = stepped || !mesh.isSettled
                }

                if (needsSurfaceDestroy) {
                    destroyEglSurface()
                    continue
                }

                if (needsSurfaceSwap) {
                    val surface = newSurface
                    if (surface == null || !surface.isValid) {
                        destroyEglSurface()
                        continue
                    }
                    if (!ensureEglContext()) continue
                    if (activeSurface !== surface) {
                        destroyEglSurface()
                        createEglSurface(surface)
                    }
                    if (eglSurface != EGL14.EGL_NO_SURFACE && localWidth > 0 && localHeight > 0) {
                        GLES30.glViewport(0, 0, localWidth, localHeight)
                    }
                }

                if (eglSurface == EGL14.EGL_NO_SURFACE) continue

                if (applyRate) {
                    activeSurface?.let { applySurfaceFrameRate(it, localFpsMode) }
                }

                if (!glInitialized) {
                    initGlObjects()
                    glInitialized = true
                }

                if (shouldClearTexture) {
                    hasUploadedTexture = false
                    has25DLayers = false
                }

                localBitmapToUpload?.let { bmp ->
                    if (!bmp.isRecycled) {
                        uploadTexture(textureId, bmp)
                        hasUploadedTexture = true
                    }
                }

                if (localLayersChanged) {
                    val bg = localBgToUpload
                    val fg = localFgToUpload
                    if (bg != null && fg != null && !bg.isRecycled && !fg.isRecycled) {
                        uploadTexture(bgTextureId, bg)
                        uploadTexture(fgTextureId, fg)
                        has25DLayers = true
                    } else {
                        has25DLayers = false
                    }
                }

                if (localClockChanged) {
                    val clk = localClockToUpload
                    if (clk != null && !clk.isRecycled) {
                        uploadTexture(clockTextureId, clk)
                        hasClockTexture = true
                    } else {
                        hasClockTexture = false
                    }
                }

                val frameStartNs = System.nanoTime()

                drawFrame(
                    localParams = localParams,
                    local25D = local25D,
                    transform = localViewTransform,
                    tiltX = localTiltX,
                    tiltY = localTiltY,
                    width = localWidth,
                    height = localHeight
                )
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)

                framesInWindow++
                val nowAfterSwapNs = System.nanoTime()
                val windowElapsedNs = nowAfterSwapNs - fpsWindowStartNs
                if (windowElapsedNs >= 400_000_000L) {
                    measuredFps = framesInWindow * 1_000_000_000f / windowElapsedNs.toFloat()
                    framesInWindow = 0
                    fpsWindowStartNs = nowAfterSwapNs
                    listener?.invoke(
                        EngineStats(
                            currentFps = measuredFps,
                            isSleeping = false,
                            activeVertexCount = mesh.activeVertices
                        )
                    )
                }

                if (localFpsMode != FpsLimitMode.AUTO && localFpsMode.targetFps > 0) {
                    val targetNs = 1_000_000_000L / localFpsMode.targetFps
                    val elapsedNs = nowAfterSwapNs - frameStartNs
                    val remainingNs = targetNs - elapsedNs
                    if (remainingNs > 500_000L) {
                        LockSupport.parkNanos(remainingNs - 250_000L)
                    }
                }
            }
        } finally {
            releaseGlAndEgl()
        }
    }

    private fun ensureEglContext(): Boolean {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
            return true
        }

        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            return false
        }

        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_NONE
        )

        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
            numConfigs[0] <= 0
        ) {
            return false
        }
        eglConfig = configs[0]

        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(
            eglDisplay,
            eglConfig,
            EGL14.EGL_NO_CONTEXT,
            contextAttribs,
            0
        )
        return eglContext != EGL14.EGL_NO_CONTEXT
    }

    private fun createEglSurface(surface: Surface) {
        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, surfaceAttribs, 0)
        if (eglSurface != EGL14.EGL_NO_SURFACE) {
            activeSurface = surface
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            EGL14.eglSwapInterval(eglDisplay, 1)
        }
    }

    private fun destroyEglSurface() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(
                eglDisplay,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT
            )
            EGL14.eglDestroySurface(eglDisplay, eglSurface)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        activeSurface = null
    }

    private fun initGlObjects() {
        shaderProgram.compile()

        val vaos = IntArray(2)
        val vbos = IntArray(3)
        val texs = IntArray(4)

        GLES30.glGenVertexArrays(2, vaos, 0)
        GLES30.glGenBuffers(3, vbos, 0)
        GLES30.glGenTextures(4, texs, 0)

        vaoId = vaos[0]
        quadVaoId = vaos[1]
        vboId = vbos[0]
        eboId = vbos[1]
        quadVboId = vbos[2]
        textureId = texs[0]
        bgTextureId = texs[1]
        fgTextureId = texs[2]
        clockTextureId = texs[3]

        val strideBytes = WigglePhysicsMesh.FLOATS_PER_VERTEX * 4

        vertexBuffer.clear()
        vertexBuffer.put(mesh.interleavedVertices)
        vertexBuffer.position(0)

        GLES30.glBindVertexArray(vaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            vertexBuffer.capacity() * 4,
            vertexBuffer,
            GLES30.GL_DYNAMIC_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            indexBuffer.capacity() * 2,
            indexBuffer,
            GLES30.GL_STATIC_DRAW
        )
        setupVertexAttributes(strideBytes)
        GLES30.glBindVertexArray(0)

        GLES30.glBindVertexArray(quadVaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            quadBuffer.capacity() * 4,
            quadBuffer,
            GLES30.GL_DYNAMIC_DRAW
        )
        setupVertexAttributes(strideBytes)
        GLES30.glBindVertexArray(0)

        texs.forEach { tid ->
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tid)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        }

        hasUploadedTexture = false
        has25DLayers = false
        hasClockTexture = false

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glClearColor(0.05f, 0.06f, 0.10f, 1f)
    }

    private fun setupVertexAttributes(strideBytes: Int) {
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, strideBytes, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, strideBytes, 2 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, strideBytes, 4 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, strideBytes, 6 * 4)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, strideBytes, 8 * 4)
    }

    private fun uploadTexture(texId: Int, bitmap: Bitmap) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
    }

    private fun drawFrame(
        localParams: PhysicsParams,
        local25D: Scene25DParams,
        transform: CanvasViewTransform,
        tiltX: Float,
        tiltY: Float,
        width: Int,
        height: Int
    ) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val safeW = max(1, width).toFloat()
        val safeH = max(1, height).toFloat()
        val viewAspect = safeH / safeW

        shaderProgram.use()
        GLES30.glUniform1f(shaderProgram.aspectUniformLocation, viewAspect)
        GLES30.glUniform1f(shaderProgram.viewZoomUniformLocation, transform.zoom)
        GLES30.glUniform2f(
            shaderProgram.viewPanUniformLocation,
            2f * transform.panPxX / safeW,
            -2f * transform.panPxY / safeH
        )
        GLES30.glUniform1f(shaderProgram.viewRotUniformLocation, -transform.rotationRad)

        if (!hasUploadedTexture) {
            GLES30.glUniform1f(shaderProgram.hasTextureUniformLocation, 0f)
            GLES30.glUniform2f(shaderProgram.layerShiftUniformLocation, 0f, 0f)
            GLES30.glUniform1f(shaderProgram.layerScaleUniformLocation, 1f)
            GLES30.glBindVertexArray(vaoId)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
            GLES30.glBindVertexArray(0)
            return
        }

        GLES30.glUniform1f(shaderProgram.hasTextureUniformLocation, 1f)

        val use25D = local25D.enabled && has25DLayers
        val pStrength = local25D.parallaxStrength

        if (use25D) {
            val (u0, v0, u1, v1) = computeCenterCropBounds(viewAspect)
            drawStaticQuad(
                texId = bgTextureId,
                left = -1f,
                top = 1f,
                right = 1f,
                bottom = -1f,
                u0 = u0,
                v0 = v0,
                u1 = u1,
                v1 = v1,
                shiftX = -tiltX * 0.28f * pStrength,
                shiftY = -tiltY * 0.16f * pStrength,
                scale = 1.06f
            )

            if (local25D.clockEnabled && hasClockTexture) {
                val halfW = 0.84f * local25D.clockScale
                val halfH = (halfW * clockAspect) / viewAspect
                val centerY = 1f - 2f * local25D.clockYNorm
                drawStaticQuad(
                    texId = clockTextureId,
                    left = -halfW,
                    top = centerY + halfH,
                    right = halfW,
                    bottom = centerY - halfH,
                    u0 = 0f,
                    v0 = 0f,
                    u1 = 1f,
                    v1 = 1f,
                    shiftX = tiltX * 0.14f * pStrength,
                    shiftY = tiltY * 0.08f * pStrength,
                    scale = 1.0f
                )
            }

            drawDeformingMesh(
                texId = fgTextureId,
                localParams = localParams,
                shiftX = tiltX * 0.55f * pStrength,
                shiftY = tiltY * 0.30f * pStrength,
                scale = 1.0f
            )
        } else {
            drawDeformingMesh(
                texId = textureId,
                localParams = localParams,
                shiftX = 0f,
                shiftY = 0f,
                scale = 1.0f
            )
            if (local25D.clockEnabled && hasClockTexture) {
                val halfW = 0.84f * local25D.clockScale
                val halfH = (halfW * clockAspect) / viewAspect
                val centerY = 1f - 2f * local25D.clockYNorm
                drawStaticQuad(
                    texId = clockTextureId,
                    left = -halfW,
                    top = centerY + halfH,
                    right = halfW,
                    bottom = centerY - halfH,
                    u0 = 0f,
                    v0 = 0f,
                    u1 = 1f,
                    v1 = 1f,
                    shiftX = 0f,
                    shiftY = 0f,
                    scale = 1.0f
                )
            }
        }
    }

    private fun drawStaticQuad(
        texId: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        shiftX: Float,
        shiftY: Float,
        scale: Float
    ) {
        val stride = WigglePhysicsMesh.FLOATS_PER_VERTEX
        quadArray.fill(0f)
        quadArray[0] = left; quadArray[1] = top; quadArray[2] = u0; quadArray[3] = v0
        quadArray[stride] = left; quadArray[stride + 1] = bottom; quadArray[stride + 2] = u0; quadArray[stride + 3] = v1
        quadArray[stride * 2] = right; quadArray[stride * 2 + 1] = top; quadArray[stride * 2 + 2] =
            u1; quadArray[stride * 2 + 3] = v0
        quadArray[stride * 3] = right; quadArray[stride * 3 + 1] = bottom; quadArray[stride * 3 + 2] =
            u1; quadArray[stride * 3 + 3] = v1

        quadBuffer.clear()
        quadBuffer.put(quadArray)
        quadBuffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVboId)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, quadBuffer.capacity() * 4, quadBuffer)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1i(shaderProgram.textureUniformLocation, 0)
        GLES30.glUniform1f(shaderProgram.glossUniformLocation, 0f)
        GLES30.glUniform1f(shaderProgram.chromaticUniformLocation, 0f)
        GLES30.glUniform1f(shaderProgram.showGridUniformLocation, 0f)
        GLES30.glUniform1f(shaderProgram.showHeatmapUniformLocation, 0f)
        GLES30.glUniform2f(shaderProgram.layerShiftUniformLocation, shiftX, shiftY)
        GLES30.glUniform1f(shaderProgram.layerScaleUniformLocation, scale)

        GLES30.glBindVertexArray(quadVaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun drawDeformingMesh(
        texId: Int,
        localParams: PhysicsParams,
        shiftX: Float,
        shiftY: Float,
        scale: Float
    ) {
        vertexBuffer.clear()
        vertexBuffer.put(mesh.interleavedVertices)
        vertexBuffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferSubData(
            GLES30.GL_ARRAY_BUFFER,
            0,
            vertexBuffer.capacity() * 4,
            vertexBuffer
        )

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1i(shaderProgram.textureUniformLocation, 0)
        GLES30.glUniform1f(shaderProgram.glossUniformLocation, localParams.glossIntensity)
        GLES30.glUniform1f(
            shaderProgram.chromaticUniformLocation,
            if (localParams.chromaticAberrationEnabled) localParams.chromaticAberrationStrength else 0f
        )
        GLES30.glUniform1f(
            shaderProgram.showGridUniformLocation,
            if (localParams.showDebugGrid) 1f else 0f
        )
        GLES30.glUniform1f(
            shaderProgram.showHeatmapUniformLocation,
            if (localParams.showHeatmap) 1f else 0f
        )
        GLES30.glUniform2f(shaderProgram.layerShiftUniformLocation, shiftX, shiftY)
        GLES30.glUniform1f(shaderProgram.layerScaleUniformLocation, scale)

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        GLES30.glBindVertexArray(0)
    }

    private data class UvBounds(val u0: Float, val v0: Float, val u1: Float, val v1: Float)

    private fun computeCenterCropBounds(viewAspect: Float): UvBounds {
        val bmpAspect = if (imageWidth > 0 && imageHeight > 0) {
            imageHeight.toFloat() / imageWidth.toFloat()
        } else {
            viewAspect
        }
        val uScale: Float
        val vScale: Float
        if (bmpAspect > viewAspect) {
            uScale = 1f
            vScale = viewAspect / bmpAspect
        } else {
            uScale = bmpAspect / viewAspect
            vScale = 1f
        }
        val u0 = (1f - uScale) * 0.5f
        val v0 = (1f - vScale) * 0.5f
        return UvBounds(u0, v0, u0 + uScale, v0 + vScale)
    }

    private fun applySurfaceFrameRate(surface: Surface, mode: FpsLimitMode) {
        if (!surface.isValid) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val rate = mode.targetFps.toFloat()
            val compatibility = if (mode == FpsLimitMode.AUTO) {
                Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
            } else {
                Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
            }
            surface.setFrameRate(
                rate,
                compatibility,
                Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            surface.setFrameRate(mode.targetFps.toFloat(), Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        }
    }

    private fun releaseGlAndEgl() {
        if (glInitialized && eglSurface != EGL14.EGL_NO_SURFACE) {
            shaderProgram.release()
            GLES30.glDeleteVertexArrays(2, intArrayOf(vaoId, quadVaoId), 0)
            GLES30.glDeleteBuffers(3, intArrayOf(vboId, eboId, quadVboId), 0)
            GLES30.glDeleteTextures(4, intArrayOf(textureId, bgTextureId, fgTextureId, clockTextureId), 0)
            glInitialized = false
        }
        destroyEglSurface()
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}
