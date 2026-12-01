package com.wiggle.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import com.wiggle.data.ActiveSceneConfig
import com.wiggle.data.ActiveScenePrefs
import com.wiggle.data.ArtworkStorage
import com.wiggle.engine.WiggleEngine
import com.wiggle.layers.ClockVisualMode
import com.wiggle.layers.GlassClockRenderer
import com.wiggle.layers.SceneLayerProcessor
import com.wiggle.sensors.WiggleHaptics
import com.wiggle.sensors.WiggleSensorController
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

class WiggleWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = WiggleWallpaperEngine()

    private inner class WiggleWallpaperEngine : Engine() {

        private lateinit var prefs: ActiveScenePrefs
        private lateinit var engine: WiggleEngine
        private lateinit var sensorController: WiggleSensorController
        private lateinit var haptics: WiggleHaptics

        private var artworkBitmap: Bitmap? = null
        private var bgLayerBitmap: Bitmap? = null
        private var fgLayerBitmap: Bitmap? = null
        private var clockBitmap: Bitmap? = null

        private var loadedArtworkModified = -1L
        private var loadedZonesModified = -1L
        private var loadedLayersModified = -1L
        private var config = ActiveSceneConfig()
        private var wasVisibleBefore = false

        private var viewWidth = 1080
        private var viewHeight = 2200
        private var touchDownX = 0f
        private var touchDownY = 0f
        private var peakHapticTriggered = false

        private val prefsListener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                reloadAll()
            }

        private val systemReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_POWER_CONNECTED -> {
                        if (config.triggers.chargerWaveEnabled) {
                            engine.triggerImpulse(0f, -22f)
                            haptics.onReleaseSnap(config.triggers.hapticsEnabled, 0.9f)
                        }
                    }

                    Intent.ACTION_TIME_TICK -> {
                        if (config.scene25D.clockEnabled) {
                            refreshClockBitmap()
                        }
                    }
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)

            prefs = ActiveScenePrefs(this@WiggleWallpaperService)
            engine = WiggleEngine(cols = 40, rows = 80)
            sensorController = WiggleSensorController(this@WiggleWallpaperService, engine)
            haptics = WiggleHaptics(this@WiggleWallpaperService)

            reloadAll()
            prefs.registerListener(prefsListener)

            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_TIME_TICK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(systemReceiver, filter)
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            val rect = holder.surfaceFrame
            if (rect.width() > 0 && rect.height() > 0) {
                viewWidth = rect.width()
                viewHeight = rect.height()
            }
            engine.attachSurface(holder.surface, rect.width(), rect.height())
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            if (width > 0 && height > 0) {
                viewWidth = width
                viewHeight = height
            }
            engine.attachSurface(holder.surface, width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            engine.detachSurface()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) {
                reloadAll()
                engine.setPaused(false)
                sensorController.start()
                if (wasVisibleBefore && config.triggers.unlockBounceEnabled) {
                    engine.triggerImpulse(6f, -14f)
                }
                wasVisibleBefore = true
            } else {
                sensorController.stop()
                engine.setPaused(true)
            }
        }

        override fun onTouchEvent(event: MotionEvent) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownX = event.x
                    touchDownY = event.y
                    peakHapticTriggered = false
                    haptics.onTapDown(config.triggers.hapticsEnabled)
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!peakHapticTriggered) {
                        val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                        if (dist > 140f) {
                            peakHapticTriggered = true
                            haptics.onTensionPeak(
                                config.triggers.hapticsEnabled,
                                config.physics.wiggleStrength * 0.6f
                            )
                        }
                    }
                }

                MotionEvent.ACTION_UP -> {
                    val dragDist = hypot(event.x - touchDownX, event.y - touchDownY)
                    if (dragDist < 28f && config.scene25D.clockEnabled && viewWidth > 0 && viewHeight > 0) {
                        val normX = event.x / viewWidth.toFloat()
                        val normY = event.y / viewHeight.toFloat()
                        if (normX in 0.14f..0.86f && abs(normY - config.scene25D.clockYNorm) < 0.12f) {
                            val toggled = if (config.clockVisualMode == ClockVisualMode.GLASS) {
                                ClockVisualMode.OUTLINE
                            } else {
                                ClockVisualMode.GLASS
                            }
                            config = config.copy(clockVisualMode = toggled)
                            prefs.save(config)
                            refreshClockBitmap()
                        }
                    }
                    haptics.onReleaseSnap(
                        config.triggers.hapticsEnabled,
                        if (peakHapticTriggered) 0.85f else 0.5f
                    )
                }

                MotionEvent.ACTION_CANCEL -> {
                    haptics.onReleaseSnap(config.triggers.hapticsEnabled, 0.5f)
                }
            }
            engine.onTouchEvent(event)
            super.onTouchEvent(event)
        }

        override fun onDestroy() {
            try {
                unregisterReceiver(systemReceiver)
            } catch (_: IllegalArgumentException) {
            }
            prefs.unregisterListener(prefsListener)
            sensorController.stop()
            engine.release()
            artworkBitmap = null
            bgLayerBitmap = null
            fgLayerBitmap = null
            clockBitmap = null
            super.onDestroy()
        }

        private fun reloadAll() {
            val ctx = this@WiggleWallpaperService
            config = prefs.load()
            engine.setPhysicsParams(config.physics.copy(showDebugGrid = false, showHeatmap = false))
            engine.setFpsLimitMode(config.fpsMode)
            engine.set25DParams(config.scene25D)

            val artFile = ArtworkStorage.getArtworkFile(ctx)
            val artMod = if (artFile.exists()) artFile.lastModified() else -1L
            if (artMod != loadedArtworkModified) {
                loadedArtworkModified = artMod
                val bmp = ArtworkStorage.loadActiveArtwork(ctx)
                artworkBitmap = bmp
                if (bmp != null) {
                    engine.setBitmap(bmp)
                } else {
                    engine.clearBitmap()
                }
            }

            val fgFile = File(ctx.applicationContext.filesDir, "layer_fg.png")
            val layersMod = if (fgFile.exists()) fgFile.lastModified() else -1L
            if (layersMod != loadedLayersModified) {
                loadedLayersModified = layersMod
                val layers = SceneLayerProcessor.loadSavedLayers(ctx)
                bgLayerBitmap = layers?.background
                fgLayerBitmap = layers?.foreground
                engine.set25DLayers(bgLayerBitmap, fgLayerBitmap)
            }

            if (config.scene25D.clockEnabled) {
                refreshClockBitmap()
            } else {
                engine.setClockBitmap(null)
            }

            val zonesFile = File(ctx.applicationContext.filesDir, "active_zones.json")
            val zonesMod = if (zonesFile.exists()) zonesFile.lastModified() else -1L
            if (zonesMod != loadedZonesModified) {
                loadedZonesModified = zonesMod
                engine.setZones(ArtworkStorage.loadZones(ctx))
            }
        }

        private fun refreshClockBitmap() {
            val clk = GlassClockRenderer.renderClockBitmap(
                fontStyle = config.clockFontStyle,
                visualMode = config.clockVisualMode,
                scale = config.scene25D.clockScale
            )
            clockBitmap = clk
            engine.setClockBitmap(clk)
        }
    }
}
