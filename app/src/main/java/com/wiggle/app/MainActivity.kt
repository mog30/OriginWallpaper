package com.wiggle.app

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.wiggle.data.ActiveSceneConfig
import com.wiggle.data.ActiveScenePrefs
import com.wiggle.data.ArtworkStorage
import com.wiggle.data.WiggleArchiveManager
import com.wiggle.data.WigglePresetSummary
import com.wiggle.engine.CanvasViewTransform
import com.wiggle.engine.EngineStats
import com.wiggle.engine.PhysicsParams
import com.wiggle.engine.TapRippleStyle
import com.wiggle.engine.WiggleEngine
import com.wiggle.layers.ClockFontStyle
import com.wiggle.layers.ClockVisualMode
import com.wiggle.layers.GlassClockRenderer
import com.wiggle.layers.SceneLayerProcessor
import com.wiggle.sensors.WiggleHaptics
import com.wiggle.sensors.WiggleSensorController
import com.wiggle.ui.EditorTool
import com.wiggle.ui.GalleryScreen
import com.wiggle.ui.ProvideLocalizedStrings
import com.wiggle.ui.SettingsScreen
import com.wiggle.ui.ZoneEditorOverlay
import com.wiggle.ui.ZoneParamsSheet
import com.wiggle.ui.theme.AppLanguage
import com.wiggle.ui.theme.WiggleTheme
import com.wiggle.ui.tr
import com.wiggle.wallpaper.WiggleWallpaperService
import com.wiggle.zones.MlKitSubjectSegmenter
import com.wiggle.zones.NormPoint
import com.wiggle.zones.WiggleZone
import com.wiggle.zones.ZoneBehaviorType
import com.wiggle.zones.ZoneMath
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class MainTab {
    GALLERY,
    EDITOR,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private lateinit var prefs: ActiveScenePrefs
    private lateinit var engine: WiggleEngine
    private lateinit var sensorController: WiggleSensorController
    private lateinit var haptics: WiggleHaptics
    private lateinit var segmenter: MlKitSubjectSegmenter
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var activeTab by mutableStateOf(MainTab.EDITOR)
    private var presetsState by mutableStateOf<List<WigglePresetSummary>>(emptyList())
    private var pendingExportPresetId: String? = null

    private var activeBitmap by mutableStateOf<Bitmap?>(null)
    private var has25DLayersState by mutableStateOf(false)
    private var zonesState by mutableStateOf<List<WiggleZone>>(emptyList())
    private var selectedZoneId by mutableStateOf<String?>(null)

    private var statsState by mutableStateOf(EngineStats())
    private var configState by mutableStateOf(ActiveSceneConfig())

    private var activeTool by mutableStateOf(EditorTool.LIVE_TEST)
    private var brushRadiusNorm by mutableFloatStateOf(0.08f)
    private var viewTransformState by mutableStateOf(CanvasViewTransform())
    private var hideUiState by mutableStateOf(false)
    private var showParamsSheet by mutableStateOf(false)
    private var selectedSheetTab by mutableIntStateOf(0)
    private var isBusyMlKit by mutableStateOf(false)

    private var viewWidth = 1080
    private var viewHeight = 2200
    private var viewAspect = 2.0f
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var peakHapticTriggered = false

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefs = ActiveScenePrefs(this)
        configState = prefs.load()

        engine = WiggleEngine(cols = 40, rows = 80)
        sensorController = WiggleSensorController(this, engine)
        haptics = WiggleHaptics(this)
        segmenter = MlKitSubjectSegmenter()

        activeBitmap = ArtworkStorage.loadActiveArtwork(this)?.also {
            engine.setBitmap(it)
        }
        SceneLayerProcessor.loadSavedLayers(this)?.let { layers ->
            has25DLayersState = true
            engine.set25DLayers(layers.background, layers.foreground)
        }
        zonesState = ArtworkStorage.loadZones(this)
        selectedZoneId = zonesState.firstOrNull()?.id
        engine.setZones(zonesState)

        engine.setPhysicsParams(configState.physics)
        engine.setFpsLimitMode(configState.fpsMode)
        engine.set25DParams(configState.scene25D)
        refreshClockTexture()

        engine.setStatsListener { stats ->
            runOnUiThread {
                statsState = stats
            }
        }

        reloadPresetsAsync()

        setContent {
            val pickMediaLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    ioExecutor.execute {
                        val bmp = ArtworkStorage.importArtworkFromUri(this, uri)
                        runOnUiThread {
                            if (bmp != null) {
                                SceneLayerProcessor.clearSavedLayers(this)
                                has25DLayersState = false
                                engine.set25DLayers(null, null)

                                activeBitmap = bmp
                                engine.setBitmap(bmp)
                                viewTransformState = CanvasViewTransform()
                                engine.setViewTransform(viewTransformState)

                                val updatedCfg = configState.copy(
                                    scene25D = configState.scene25D.copy(enabled = false)
                                )
                                updateConfig(updatedCfg)

                                if (zonesState.isEmpty()) {
                                    activeTool = EditorTool.LASSO
                                }
                            } else {
                                showLocalizedToast(R.string.toast_image_error)
                            }
                        }
                    }
                }
            }

            val exportWiggleLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/octet-stream")
            ) { destUri ->
                val presetId = pendingExportPresetId
                pendingExportPresetId = null
                if (destUri != null && presetId != null) {
                    ioExecutor.execute {
                        val ok = WiggleArchiveManager.exportPresetToUri(this, presetId, destUri)
                        runOnUiThread {
                            if (ok) showLocalizedToast(R.string.gallery_export_ok)
                        }
                    }
                }
            }

            val importWiggleLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { srcUri ->
                if (srcUri != null) {
                    ioExecutor.execute {
                        val imported = WiggleArchiveManager.importWiggleArchive(this, srcUri)
                        val refreshed = WiggleArchiveManager.listPresets(this)
                        runOnUiThread {
                            presetsState = refreshed
                            showLocalizedToast(
                                if (imported != null) R.string.gallery_import_ok else R.string.gallery_import_err
                            )
                        }
                    }
                }
            }

            ProvideLocalizedStrings(language = configState.appLanguage) {
                WiggleTheme {
                    LaunchedEffect(activeTab) {
                        val inEditor = activeTab == MainTab.EDITOR
                        engine.setPaused(!inEditor)
                        if (!inEditor) {
                            hideUiState = false
                            showParamsSheet = false
                        }
                    }

                    val showBottomBar = !(activeTab == MainTab.EDITOR && hideUiState)

                    Scaffold(
                        contentWindowInsets = WindowInsets(0),
                        containerColor = MaterialTheme.colorScheme.surface,
                        bottomBar = {
                            AnimatedVisibility(
                                visible = showBottomBar,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                ShortNavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    ShortNavigationBarItem(
                                        selected = activeTab == MainTab.GALLERY,
                                        onClick = { activeTab = MainTab.GALLERY },
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.PhotoLibrary,
                                                contentDescription = tr(R.string.tab_gallery)
                                            )
                                        },
                                        label = { Text(tr(R.string.tab_gallery)) }
                                    )
                                    ShortNavigationBarItem(
                                        selected = activeTab == MainTab.EDITOR,
                                        onClick = { activeTab = MainTab.EDITOR },
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoFixHigh,
                                                contentDescription = tr(R.string.tab_editor)
                                            )
                                        },
                                        label = { Text(tr(R.string.tab_editor)) }
                                    )
                                    ShortNavigationBarItem(
                                        selected = activeTab == MainTab.SETTINGS,
                                        onClick = { activeTab = MainTab.SETTINGS },
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Settings,
                                                contentDescription = tr(R.string.tab_settings)
                                            )
                                        },
                                        label = { Text(tr(R.string.tab_settings)) }
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        when (activeTab) {
                            MainTab.GALLERY -> {
                                GalleryScreen(
                                    presets = presetsState,
                                    hasActiveArtwork = activeBitmap != null,
                                    bottomBarPadding = innerPadding,
                                    onSaveCurrentPreset = { name ->
                                        ioExecutor.execute {
                                            WiggleArchiveManager.saveCurrentAsPreset(
                                                context = this@MainActivity,
                                                name = name,
                                                config = configState,
                                                zones = zonesState
                                            )
                                            val updated = WiggleArchiveManager.listPresets(this@MainActivity)
                                            runOnUiThread {
                                                presetsState = updated
                                                showLocalizedToast(R.string.gallery_preset_saved)
                                            }
                                        }
                                    },
                                    onLoadPreset = { preset ->
                                        ioExecutor.execute {
                                            val loaded = WiggleArchiveManager.loadPresetIntoActive(
                                                context = this@MainActivity,
                                                presetId = preset.id,
                                                currentConfig = configState
                                            )
                                            val bmp = ArtworkStorage.loadActiveArtwork(this@MainActivity)
                                            val layers = SceneLayerProcessor.loadSavedLayers(this@MainActivity)
                                            runOnUiThread {
                                                if (loaded != null && bmp != null) {
                                                    val (restoredCfg, restoredZones) = loaded
                                                    configState = restoredCfg
                                                    zonesState = restoredZones
                                                    selectedZoneId = restoredZones.firstOrNull()?.id
                                                    activeBitmap = bmp
                                                    has25DLayersState = layers != null

                                                    engine.setBitmap(bmp)
                                                    engine.set25DLayers(layers?.background, layers?.foreground)
                                                    engine.setZones(restoredZones)
                                                    engine.setPhysicsParams(restoredCfg.physics)
                                                    engine.setFpsLimitMode(restoredCfg.fpsMode)
                                                    engine.set25DParams(restoredCfg.scene25D)
                                                    refreshClockTexture()

                                                    activeTab = MainTab.EDITOR
                                                    activeTool = EditorTool.LIVE_TEST
                                                    showLocalizedToast(R.string.gallery_preset_loaded)
                                                }
                                            }
                                        }
                                    },
                                    onExportPreset = { preset ->
                                        pendingExportPresetId = preset.id
                                        val safeFile = preset.name
                                            .replace(Regex("[^a-zA-Z0-9а-яА-Я_-]"), "_")
                                            .ifBlank { "scene" }
                                        exportWiggleLauncher.launch("$safeFile.wiggle")
                                    },
                                    onImportWiggle = {
                                        importWiggleLauncher.launch(arrayOf("*/*"))
                                    },
                                    onDeletePreset = { preset ->
                                        ioExecutor.execute {
                                            WiggleArchiveManager.deletePreset(this@MainActivity, preset.id)
                                            val updated = WiggleArchiveManager.listPresets(this@MainActivity)
                                            runOnUiThread { presetsState = updated }
                                        }
                                    }
                                )
                            }

                            MainTab.EDITOR -> {
                                EditorScreen(
                                    hasArtwork = activeBitmap != null,
                                    has25DLayers = has25DLayersState,
                                    stats = statsState,
                                    config = configState,
                                    zones = zonesState,
                                    selectedZoneId = selectedZoneId,
                                    activeTool = activeTool,
                                    brushRadiusNorm = brushRadiusNorm,
                                    viewTransform = viewTransformState,
                                    hideUi = hideUiState,
                                    showParamsSheet = showParamsSheet,
                                    selectedSheetTab = selectedSheetTab,
                                    isBusyMlKit = isBusyMlKit,
                                    bottomBarPadding = innerPadding,
                                    onPickArtwork = {
                                        pickMediaLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onToggleHideUi = { hideUiState = !hideUiState },
                                    onViewTransformChange = { nextTransform ->
                                        viewTransformState = nextTransform
                                        engine.setViewTransform(nextTransform)
                                    },
                                    onResetViewTransform = {
                                        viewTransformState = CanvasViewTransform()
                                        engine.setViewTransform(viewTransformState)
                                    },
                                    onSelectTool = { tool ->
                                        if (tool != EditorTool.LIVE_TEST && zonesState.isEmpty()) {
                                            addNewZone(localizedContext().getString(R.string.zones_default_name, 1))
                                        }
                                        activeTool = tool
                                    },
                                    onBrushRadiusChange = { brushRadiusNorm = it },
                                    onShowParamsSheetChange = { showParamsSheet = it },
                                    onSelectSheetTab = { selectedSheetTab = it },
                                    onConfigChange = { newConfig -> updateConfig(newConfig) },
                                    onGenerate25DLayers = { generate25DLayers() },
                                    onUpdateZone = { updatedZone ->
                                        val next = zonesState.map { if (it.id == updatedZone.id) updatedZone else it }
                                        applyZonesInMemory(next, saveToDisk = true)
                                    },
                                    onUpdateZoneMaskLive = { zoneId, newMask, clearPoly ->
                                        val next = zonesState.map { z ->
                                            if (z.id == zoneId) {
                                                z.copy(
                                                    maskBase64 = newMask,
                                                    polygonPoints = if (clearPoly) emptyList() else z.polygonPoints
                                                )
                                            } else {
                                                z
                                            }
                                        }
                                        applyZonesInMemory(next, saveToDisk = false)
                                    },
                                    onLassoComplete = { zoneId, polygon, maskBase64 ->
                                        val next = zonesState.map { z ->
                                            if (z.id == zoneId) {
                                                z.copy(polygonPoints = polygon, maskBase64 = maskBase64)
                                            } else {
                                                z
                                            }
                                        }
                                        applyZonesInMemory(next, saveToDisk = true)
                                    },
                                    onPivotChange = { zoneId, px, py ->
                                        val next = zonesState.map { z ->
                                            if (z.id == zoneId) z.copy(pivotX = px, pivotY = py) else z
                                        }
                                        applyZonesInMemory(next, saveToDisk = false)
                                    },
                                    onStrokeFinished = { persistZonesAsync(zonesState) },
                                    onSelectZone = { id -> selectedZoneId = id },
                                    onAddZone = { defaultName -> addNewZone(defaultName) },
                                    onFillWholeScreen = { id -> fillZoneWholeScreen(id) },
                                    onClearMask = { id -> clearZoneMask(id) },
                                    onDeleteZone = { id ->
                                        val next = zonesState.filterNot { it.id == id }
                                        applyZonesInMemory(next, saveToDisk = true)
                                        if (selectedZoneId == id) {
                                            selectedZoneId = next.firstOrNull()?.id
                                        }
                                    },
                                    onMoveZIndex = { id, delta ->
                                        val next = zonesState.map {
                                            if (it.id == id) it.copy(zIndex = it.zIndex + delta) else it
                                        }
                                        applyZonesInMemory(next, saveToDisk = true)
                                    },
                                    onMlKitTap = { normX, normY -> runMlKitSegmentation(normX, normY) },
                                    onAttachSurface = { surface, w, h ->
                                        if (w > 0 && h > 0) {
                                            viewWidth = w
                                            viewHeight = h
                                            viewAspect = h.toFloat() / w.toFloat()
                                        }
                                        engine.attachSurface(surface, w, h)
                                    },
                                    onDetachSurface = { engine.detachSurface() },
                                    onTouchSurface = { event -> handleTouchWithHaptics(event) },
                                    onKickShake = {
                                        engine.triggerImpulse(16f, -12f)
                                        haptics.onReleaseSnap(configState.triggers.hapticsEnabled, 0.85f)
                                    },
                                    onApplyLiveWallpaper = { openLiveWallpaperPicker() }
                                )
                            }

                            MainTab.SETTINGS -> {
                                SettingsScreen(
                                    config = configState,
                                    bottomBarPadding = innerPadding,
                                    onConfigChange = { newConfig -> updateConfig(newConfig) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun localizedContext(): Context {
        return when (configState.appLanguage) {
            AppLanguage.SYSTEM -> this
            AppLanguage.RU -> createLocaleContext("ru")
            AppLanguage.EN -> createLocaleContext("en")
        }
    }

    private fun createLocaleContext(tag: String): Context {
        val cfg = Configuration(resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(tag))
        return createConfigurationContext(cfg)
    }

    private fun showLocalizedToast(@StringRes resId: Int) {
        Toast.makeText(this, localizedContext().getString(resId), Toast.LENGTH_SHORT).show()
    }

    private fun updateConfig(newConfig: ActiveSceneConfig) {
        val clockDirty = newConfig.clockFontStyle != configState.clockFontStyle ||
                newConfig.clockVisualMode != configState.clockVisualMode ||
                newConfig.scene25D.clockEnabled != configState.scene25D.clockEnabled ||
                newConfig.scene25D.clockScale != configState.scene25D.clockScale
        configState = newConfig
        engine.setPhysicsParams(newConfig.physics)
        engine.setFpsLimitMode(newConfig.fpsMode)
        engine.set25DParams(newConfig.scene25D)
        if (clockDirty) {
            refreshClockTexture()
        }
        prefs.save(newConfig)
    }

    private fun reloadPresetsAsync() {
        ioExecutor.execute {
            val list = WiggleArchiveManager.listPresets(this)
            runOnUiThread { presetsState = list }
        }
    }

    private fun refreshClockTexture() {
        if (!configState.scene25D.clockEnabled) {
            engine.setClockBitmap(null)
            return
        }
        val clk = GlassClockRenderer.renderClockBitmap(
            fontStyle = configState.clockFontStyle,
            visualMode = configState.clockVisualMode,
            scale = configState.scene25D.clockScale
        )
        engine.setClockBitmap(clk)
    }

    private fun generate25DLayers() {
        val bmp = activeBitmap ?: return
        if (isBusyMlKit) return
        isBusyMlKit = true

        SceneLayerProcessor.generate25DLayers(
            context = this,
            source = bmp,
            onSuccess = { layers ->
                runOnUiThread {
                    isBusyMlKit = false
                    has25DLayersState = true
                    engine.set25DLayers(layers.background, layers.foreground)
                    updateConfig(configState.copy(scene25D = configState.scene25D.copy(enabled = true)))
                }
            },
            onError = { msg ->
                runOnUiThread {
                    isBusyMlKit = false
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun addNewZone(defaultName: String): WiggleZone {
        val nextZ = (zonesState.maxOfOrNull { it.zIndex } ?: -1) + 1
        val newZone = WiggleZone(
            name = defaultName,
            zIndex = nextZ
        )
        val next = zonesState + newZone
        applyZonesInMemory(next, saveToDisk = true)
        selectedZoneId = newZone.id
        return newZone
    }

    private fun fillZoneWholeScreen(zoneId: String) {
        val next = zonesState.map { z ->
            if (z.id == zoneId) {
                val full = ByteArray(z.maskWidth * z.maskHeight) { 255.toByte() }
                z.copy(maskBase64 = ZoneMath.encodeMask(full), polygonPoints = emptyList())
            } else {
                z
            }
        }
        applyZonesInMemory(next, saveToDisk = true)
    }

    private fun clearZoneMask(zoneId: String) {
        val next = zonesState.map { z ->
            if (z.id == zoneId) {
                val empty = ByteArray(z.maskWidth * z.maskHeight)
                z.copy(maskBase64 = ZoneMath.encodeMask(empty), polygonPoints = emptyList())
            } else {
                z
            }
        }
        applyZonesInMemory(next, saveToDisk = true)
    }

    private fun runMlKitSegmentation(normX: Float, normY: Float) {
        val bmp = activeBitmap ?: return
        if (isBusyMlKit) return
        val fallbackName = localizedContext().getString(R.string.zones_default_name, zonesState.size + 1)
        val targetZone = zonesState.firstOrNull { it.id == selectedZoneId } ?: addNewZone(fallbackName)

        isBusyMlKit = true
        segmenter.segmentAtTap(
            bitmap = bmp,
            normTapX = normX,
            normTapY = normY,
            viewAspect = viewAspect,
            maskWidth = targetZone.maskWidth,
            maskHeight = targetZone.maskHeight,
            onSuccess = { maskBytes ->
                runOnUiThread {
                    isBusyMlKit = false
                    val encoded = ZoneMath.encodeMask(maskBytes)
                    val next = zonesState.map { z ->
                        if (z.id == targetZone.id) {
                            z.copy(maskBase64 = encoded, polygonPoints = emptyList())
                        } else {
                            z
                        }
                    }
                    applyZonesInMemory(next, saveToDisk = true)
                }
            },
            onError = { msg ->
                runOnUiThread {
                    isBusyMlKit = false
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun applyZonesInMemory(next: List<WiggleZone>, saveToDisk: Boolean) {
        zonesState = next
        engine.setZones(next)
        if (saveToDisk) {
            persistZonesAsync(next)
        }
    }

    private fun persistZonesAsync(snapshot: List<WiggleZone>) {
        ioExecutor.execute {
            ArtworkStorage.saveZones(this, snapshot)
        }
    }

    private fun handleTouchWithHaptics(event: MotionEvent): Boolean {
        val hapticsOn = configState.triggers.hapticsEnabled
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                peakHapticTriggered = false
                haptics.onTapDown(hapticsOn)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!peakHapticTriggered) {
                    val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                    if (dist > 140f) {
                        peakHapticTriggered = true
                        haptics.onTensionPeak(
                            hapticsOn,
                            configState.physics.wiggleStrength * 0.6f
                        )
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                val dragDist = hypot(event.x - touchDownX, event.y - touchDownY)
                if (dragDist < 28f && configState.scene25D.clockEnabled && viewWidth > 0 && viewHeight > 0) {
                    val normX = event.x / viewWidth.toFloat()
                    val normY = event.y / viewHeight.toFloat()
                    if (normX in 0.14f..0.86f && abs(normY - configState.scene25D.clockYNorm) < 0.12f) {
                        val toggled = if (configState.clockVisualMode == ClockVisualMode.GLASS) {
                            ClockVisualMode.OUTLINE
                        } else {
                            ClockVisualMode.GLASS
                        }
                        updateConfig(configState.copy(clockVisualMode = toggled))
                    }
                }
                haptics.onReleaseSnap(
                    hapticsOn,
                    if (peakHapticTriggered) 0.85f else 0.5f
                )
            }

            MotionEvent.ACTION_CANCEL -> {
                haptics.onReleaseSnap(hapticsOn, 0.5f)
            }
        }
        return engine.onTouchEvent(event)
    }

    private fun openLiveWallpaperPicker() {
        prefs.save(configState)
        ArtworkStorage.saveZones(this, zonesState)
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this@MainActivity, WiggleWallpaperService::class.java)
            )
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }
    }

    override fun onResume() {
        super.onResume()
        engine.setPaused(activeTab != MainTab.EDITOR)
        sensorController.start()
    }

    override fun onPause() {
        persistZonesAsync(zonesState)
        sensorController.stop()
        engine.setPaused(true)
        super.onPause()
    }

    override fun onDestroy() {
        sensorController.stop()
        segmenter.release()
        engine.release()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }
}

@SuppressLint("ClickableViewAccessibility")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorScreen(
    hasArtwork: Boolean,
    has25DLayers: Boolean,
    stats: EngineStats,
    config: ActiveSceneConfig,
    zones: List<WiggleZone>,
    selectedZoneId: String?,
    activeTool: EditorTool,
    brushRadiusNorm: Float,
    viewTransform: CanvasViewTransform,
    hideUi: Boolean,
    showParamsSheet: Boolean,
    selectedSheetTab: Int,
    isBusyMlKit: Boolean,
    bottomBarPadding: PaddingValues,
    onPickArtwork: () -> Unit,
    onToggleHideUi: () -> Unit,
    onViewTransformChange: (CanvasViewTransform) -> Unit,
    onResetViewTransform: () -> Unit,
    onSelectTool: (EditorTool) -> Unit,
    onBrushRadiusChange: (Float) -> Unit,
    onShowParamsSheetChange: (Boolean) -> Unit,
    onSelectSheetTab: (Int) -> Unit,
    onConfigChange: (ActiveSceneConfig) -> Unit,
    onGenerate25DLayers: () -> Unit,
    onUpdateZone: (WiggleZone) -> Unit,
    onUpdateZoneMaskLive: (zoneId: String, newMaskBase64: String, clearPoly: Boolean) -> Unit,
    onLassoComplete: (zoneId: String, polygon: List<NormPoint>, maskBase64: String) -> Unit,
    onPivotChange: (zoneId: String, pivotX: Float, pivotY: Float) -> Unit,
    onStrokeFinished: () -> Unit,
    onSelectZone: (String) -> Unit,
    onAddZone: (String) -> Unit,
    onFillWholeScreen: (String) -> Unit,
    onClearMask: (String) -> Unit,
    onDeleteZone: (String) -> Unit,
    onMoveZIndex: (String, Int) -> Unit,
    onMlKitTap: (Float, Float) -> Unit,
    onAttachSurface: (Surface, Int, Int) -> Unit,
    onDetachSurface: () -> Unit,
    onTouchSurface: (MotionEvent) -> Boolean,
    onKickShake: () -> Unit,
    onApplyLiveWallpaper: () -> Unit
) {
    val params = config.physics
    val scene25D = config.scene25D
    val selectedZone = zones.firstOrNull { it.id == selectedZoneId }
    val isZoomedOrRotated = abs(viewTransform.zoom - 1f) > 0.02f ||
            abs(viewTransform.rotationRad) > 0.02f ||
            abs(viewTransform.panPxX) > 4f ||
            abs(viewTransform.panPxY) > 4f

    fun updateParams(transform: (PhysicsParams) -> PhysicsParams) {
        onConfigChange(config.copy(physics = transform(params)))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            val rect = holder.surfaceFrame
                            onAttachSurface(holder.surface, rect.width(), rect.height())
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int
                        ) {
                            onAttachSurface(holder.surface, width, height)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            onDetachSurface()
                        }
                    })
                    setOnTouchListener { _, event ->
                        onTouchSurface(event)
                    }
                }
            }
        )

        if (hasArtwork) {
            ZoneEditorOverlay(
                zones = zones,
                selectedZoneId = selectedZoneId,
                activeTool = activeTool,
                brushRadiusNorm = brushRadiusNorm,
                showHeatmap = params.showHeatmap,
                viewTransform = viewTransform,
                onViewTransformChange = onViewTransformChange,
                onUpdateZoneMask = onUpdateZoneMaskLive,
                onLassoComplete = onLassoComplete,
                onMlKitTap = onMlKitTap,
                onPivotChange = onPivotChange,
                onStrokeFinished = onStrokeFinished
            )
        } else if (!hideUi) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomBarPadding.calculateBottomPadding())
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                ElevatedCard(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = tr(R.string.empty_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = tr(R.string.empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onPickArtwork) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr(R.string.empty_pick_btn), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!hideUi) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        modifier = Modifier.widthIn(min = 96.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(
                                        color = if (stats.isSleeping) {
                                            MaterialTheme.colorScheme.outline
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        shape = CircleShape
                                    )
                            )
                            Text(
                                text = if (stats.isSleeping) {
                                    tr(R.string.status_sleeping)
                                } else {
                                    "${stats.currentFps.roundToInt()} FPS"
                                },
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!hideUi) {
                        FilledTonalIconButton(onClick = onPickArtwork) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = tr(R.string.btn_photo)
                            )
                        }

                        if (hasArtwork) {
                            FilledTonalIconToggleButton(
                                checked = params.showHeatmap,
                                onCheckedChange = { updateParams { it.copy(showHeatmap = !it.showHeatmap) } }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = tr(R.string.btn_heatmap)
                                )
                            }

                            FilledTonalIconToggleButton(
                                checked = params.showDebugGrid,
                                onCheckedChange = { updateParams { it.copy(showDebugGrid = !it.showDebugGrid) } }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GridOn,
                                    contentDescription = tr(R.string.btn_grid)
                                )
                            }
                        }
                    }

                    if (hasArtwork) {
                        FilledTonalIconButton(
                            onClick = onToggleHideUi,
                            colors = if (hideUi) {
                                IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                                )
                            } else {
                                IconButtonDefaults.filledTonalIconButtonColors()
                            }
                        ) {
                            Icon(
                                imageVector = if (hideUi) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = tr(R.string.btn_hide_ui)
                            )
                        }
                    }
                }
            }

            if (!hideUi && hasArtwork && isZoomedOrRotated) {
                AssistChip(
                    onClick = onResetViewTransform,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(tr(R.string.btn_reset_view), maxLines = 1, softWrap = false) }
                )
            }

            if (!hideUi && isBusyMlKit) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        AnimatedVisibility(
            visible = hasArtwork && !hideUi,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomBarPadding.calculateBottomPadding() + 14.dp)
                .padding(horizontal = 16.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTool) {
                    EditorTool.BRUSH, EditorTool.ERASER -> {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                            tonalElevation = 3.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconToggleButton(
                                    checked = activeTool == EditorTool.ERASER,
                                    onCheckedChange = { erase ->
                                        onSelectTool(if (erase) EditorTool.ERASER else EditorTool.BRUSH)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CleaningServices,
                                        contentDescription = tr(R.string.tool_eraser)
                                    )
                                }
                                Slider(
                                    value = brushRadiusNorm,
                                    onValueChange = onBrushRadiusChange,
                                    valueRange = 0.025f..0.22f,
                                    modifier = Modifier.width(150.dp)
                                )
                            }
                        }
                    }

                    EditorTool.LIVE_TEST -> {
                        FilledTonalButton(onClick = onKickShake) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = tr(R.string.btn_shake),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr(R.string.btn_shake), maxLines = 1, softWrap = false)
                        }
                    }

                    else -> {
                        if (selectedZone?.behavior == ZoneBehaviorType.PENDULUM) {
                            AssistChip(
                                onClick = { onSelectTool(EditorTool.PIVOT) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.MyLocation,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(tr(R.string.tool_pivot), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                val toolbarColors = FloatingToolbarDefaults.standardFloatingToolbarColors()
                val toggleColors = IconButtonDefaults.iconToggleButtonColors(
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )

                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = toolbarColors,
                    floatingActionButton = {
                        FloatingToolbarDefaults.VibrantFloatingActionButton(
                            onClick = onApplyLiveWallpaper
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wallpaper,
                                contentDescription = tr(R.string.btn_apply_wallpaper)
                            )
                        }
                    }
                ) {
                    IconToggleButton(
                        checked = activeTool == EditorTool.LIVE_TEST,
                        onCheckedChange = { onSelectTool(EditorTool.LIVE_TEST) },
                        colors = toggleColors
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = tr(R.string.tool_live_test)
                        )
                    }
                    IconToggleButton(
                        checked = activeTool == EditorTool.LASSO,
                        onCheckedChange = { onSelectTool(EditorTool.LASSO) },
                        colors = toggleColors
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gesture,
                            contentDescription = tr(R.string.tool_lasso)
                        )
                    }
                    IconToggleButton(
                        checked = activeTool == EditorTool.BRUSH || activeTool == EditorTool.ERASER,
                        onCheckedChange = { onSelectTool(EditorTool.BRUSH) },
                        colors = toggleColors
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Brush,
                            contentDescription = tr(R.string.tool_brush)
                        )
                    }
                    IconToggleButton(
                        checked = activeTool == EditorTool.ML_TAP,
                        onCheckedChange = { onSelectTool(EditorTool.ML_TAP) },
                        colors = toggleColors
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = tr(R.string.tool_ml_tap)
                        )
                    }
                    IconButton(onClick = { onShowParamsSheetChange(true) }) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = tr(R.string.btn_params)
                        )
                    }
                }
            }
        }
    }

    if (showParamsSheet && hasArtwork) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

        ModalBottomSheet(
            onDismissRequest = { onShowParamsSheetChange(false) },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ToggleButton(
                        checked = selectedSheetTab == 0,
                        onCheckedChange = { if (it) onSelectSheetTab(0) }
                    ) {
                        Text(tr(R.string.sheet_tab_zones), maxLines = 1, softWrap = false)
                    }
                    ToggleButton(
                        checked = selectedSheetTab == 1,
                        onCheckedChange = { if (it) onSelectSheetTab(1) }
                    ) {
                        Text(tr(R.string.sheet_tab_depth), maxLines = 1, softWrap = false)
                    }
                    ToggleButton(
                        checked = selectedSheetTab == 2,
                        onCheckedChange = { if (it) onSelectSheetTab(2) }
                    ) {
                        Text(tr(R.string.sheet_tab_effects), maxLines = 1, softWrap = false)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedSheetTab) {
                        0 -> {
                            ZoneParamsSheet(
                                zones = zones,
                                selectedZone = selectedZone,
                                onSelectZone = onSelectZone,
                                onAddZone = onAddZone,
                                onFillWholeScreen = onFillWholeScreen,
                                onClearMask = onClearMask,
                                onDeleteZone = onDeleteZone,
                                onMoveZIndex = onMoveZIndex,
                                onUpdateZone = onUpdateZone
                            )
                        }

                        1 -> {
                            Text(
                                text = tr(R.string.depth_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Button(
                                onClick = onGenerate25DLayers,
                                enabled = !isBusyMlKit,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tr(if (has25DLayers) R.string.depth_regenerate else R.string.depth_generate),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (has25DLayers) {
                                SheetSwitchRow(
                                    label = tr(R.string.depth_enable),
                                    checked = scene25D.enabled,
                                    onCheckedChange = { v ->
                                        onConfigChange(config.copy(scene25D = scene25D.copy(enabled = v)))
                                    }
                                )
                                if (scene25D.enabled) {
                                    SheetSliderRow(
                                        label = tr(R.string.depth_parallax),
                                        value = scene25D.parallaxStrength,
                                        range = 0f..1.5f,
                                        display = String.format("%.2f", scene25D.parallaxStrength),
                                        onValueChange = { v ->
                                            onConfigChange(config.copy(scene25D = scene25D.copy(parallaxStrength = v)))
                                        }
                                    )
                                }
                            }

                            HorizontalDivider()

                            SheetSwitchRow(
                                label = tr(R.string.clock_enable),
                                checked = scene25D.clockEnabled,
                                onCheckedChange = { v ->
                                    onConfigChange(config.copy(scene25D = scene25D.copy(clockEnabled = v)))
                                }
                            )
                            if (scene25D.clockEnabled) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ClockFontStyle.entries.forEach { font ->
                                        val fontLabel = when (font) {
                                            ClockFontStyle.ROUNDED -> tr(R.string.clock_font_rounded)
                                            ClockFontStyle.SERIF -> tr(R.string.clock_font_serif)
                                            ClockFontStyle.CONDENSED -> tr(R.string.clock_font_condensed)
                                            ClockFontStyle.MONO -> tr(R.string.clock_font_mono)
                                        }
                                        AssistChip(
                                            onClick = { onConfigChange(config.copy(clockFontStyle = font)) },
                                            label = { Text(fontLabel, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ClockVisualMode.entries.forEach { mode ->
                                        val modeLabel = when (mode) {
                                            ClockVisualMode.GLASS -> tr(R.string.clock_mode_glass)
                                            ClockVisualMode.OUTLINE -> tr(R.string.clock_mode_outline)
                                        }
                                        ToggleButton(
                                            checked = config.clockVisualMode == mode,
                                            onCheckedChange = {
                                                if (it) onConfigChange(config.copy(clockVisualMode = mode))
                                            }
                                        ) {
                                            Text(modeLabel, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                SheetSliderRow(
                                    label = tr(R.string.clock_pos_y),
                                    value = scene25D.clockYNorm,
                                    range = 0.12f..0.78f,
                                    display = "${(scene25D.clockYNorm * 100).roundToInt()}%",
                                    onValueChange = { v ->
                                        onConfigChange(config.copy(scene25D = scene25D.copy(clockYNorm = v)))
                                    }
                                )
                                SheetSliderRow(
                                    label = tr(R.string.clock_scale),
                                    value = scene25D.clockScale,
                                    range = 0.65f..1.35f,
                                    display = String.format("%.2f", scene25D.clockScale),
                                    onValueChange = { v ->
                                        onConfigChange(config.copy(scene25D = scene25D.copy(clockScale = v)))
                                    }
                                )
                            }
                        }

                        else -> {
                            SheetSliderRow(
                                label = tr(R.string.param_touch_radius),
                                value = params.touchRadius,
                                range = 0.15f..1.20f,
                                display = String.format("%.2f", params.touchRadius),
                                onValueChange = { v -> updateParams { it.copy(touchRadius = v) } }
                            )

                            HorizontalDivider()

                            SheetSwitchRow(
                                label = tr(R.string.effect_tap_ripple),
                                checked = params.tapRippleEnabled,
                                onCheckedChange = { v -> updateParams { it.copy(tapRippleEnabled = v) } }
                            )
                            if (params.tapRippleEnabled) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TapRippleStyle.entries.forEach { style ->
                                        val styleLabel = when (style) {
                                            TapRippleStyle.JELLY_WAVE -> tr(R.string.ripple_jelly_wave)
                                            TapRippleStyle.PUDDLE -> tr(R.string.ripple_puddle)
                                        }
                                        ToggleButton(
                                            checked = params.tapRippleStyle == style,
                                            onCheckedChange = {
                                                if (it) updateParams { it.copy(tapRippleStyle = style) }
                                            }
                                        ) {
                                            Text(styleLabel, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                SheetSliderRow(
                                    label = tr(R.string.param_ripple_radius),
                                    value = params.tapRippleRadius,
                                    range = 0.15f..1.30f,
                                    display = String.format("%.2f", params.tapRippleRadius),
                                    onValueChange = { v -> updateParams { it.copy(tapRippleRadius = v) } }
                                )
                                SheetSliderRow(
                                    label = tr(R.string.param_ripple_strength),
                                    value = params.tapRippleStrength,
                                    range = 0.2f..2.5f,
                                    display = String.format("%.2f", params.tapRippleStrength),
                                    onValueChange = { v -> updateParams { it.copy(tapRippleStrength = v) } }
                                )
                                SheetSliderRow(
                                    label = tr(R.string.param_ripple_duration),
                                    value = params.tapRippleDuration,
                                    range = 0.15f..0.90f,
                                    display = tr(R.string.unit_ms, (params.tapRippleDuration * 1000).roundToInt()),
                                    onValueChange = { v -> updateParams { it.copy(tapRippleDuration = v) } }
                                )
                            }

                            HorizontalDivider()

                            SheetSwitchRow(
                                label = tr(R.string.effect_chromatic),
                                checked = params.chromaticAberrationEnabled,
                                onCheckedChange = { v ->
                                    updateParams { it.copy(chromaticAberrationEnabled = v) }
                                }
                            )
                            if (params.chromaticAberrationEnabled) {
                                SheetSliderRow(
                                    label = tr(R.string.param_chromatic_strength),
                                    value = params.chromaticAberrationStrength,
                                    range = 0.05f..1.50f,
                                    display = String.format("%.2f", params.chromaticAberrationStrength),
                                    onValueChange = { v ->
                                        updateParams { it.copy(chromaticAberrationStrength = v) }
                                    }
                                )
                            }
                            SheetSliderRow(
                                label = tr(R.string.param_gloss),
                                value = params.glossIntensity,
                                range = 0f..1.5f,
                                display = String.format("%.2f", params.glossIntensity),
                                onValueChange = { v -> updateParams { it.copy(glossIntensity = v) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun SheetSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = display,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}
