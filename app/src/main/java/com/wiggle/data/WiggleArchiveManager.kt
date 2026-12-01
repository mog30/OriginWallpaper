package com.wiggle.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.wiggle.engine.AxisLock
import com.wiggle.engine.FpsLimitMode
import com.wiggle.engine.PhysicsParams
import com.wiggle.engine.Scene25DParams
import com.wiggle.engine.TapRippleStyle
import com.wiggle.layers.ClockFontStyle
import com.wiggle.layers.ClockVisualMode
import com.wiggle.layers.SceneLayerProcessor
import com.wiggle.zones.WiggleZone
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class WiggleArchiveScene(
    val name: String,
    val createdAtMs: Long,
    val zones: List<WiggleZone>,
    val fpsModeName: String = FpsLimitMode.AUTO.name,
    val touchRadius: Float = 0.55f,
    val tapRippleEnabled: Boolean = true,
    val tapRippleStyleName: String = TapRippleStyle.JELLY_WAVE.name,
    val tapRippleRadius: Float = 0.55f,
    val tapRippleStrength: Float = 1.0f,
    val tapRippleDuration: Float = 0.36f,
    val chromaticAberrationEnabled: Boolean = true,
    val chromaticAberrationStrength: Float = 0.45f,
    val glossIntensity: Float = 0.45f,
    val scene25DEnabled: Boolean = false,
    val parallaxStrength: Float = 0.55f,
    val clockEnabled: Boolean = false,
    val clockYNorm: Float = 0.24f,
    val clockScale: Float = 1.0f,
    val clockFontName: String = ClockFontStyle.ROUNDED.name,
    val clockVisualName: String = ClockVisualMode.GLASS.name
)

data class WigglePresetSummary(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val zoneCount: Int,
    val has25D: Boolean,
    val thumbnail: Bitmap?
)

object WiggleArchiveManager {

    private const val PRESETS_DIR = "presets"
    private const val SCENE_JSON = "scene.json"
    private const val ARTWORK_PNG = "artwork.png"
    private const val BG_PNG = "layer_bg.png"
    private const val FG_PNG = "layer_fg.png"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private fun presetsRoot(context: Context): File =
        File(context.applicationContext.filesDir, PRESETS_DIR).apply { mkdirs() }

    fun listPresets(context: Context): List<WigglePresetSummary> {
        val root = presetsRoot(context)
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val sceneFile = File(dir, SCENE_JSON)
            val artFile = File(dir, ARTWORK_PNG)
            if (!sceneFile.exists() || !artFile.exists()) return@mapNotNull null
            try {
                val scene = json.decodeFromString<WiggleArchiveScene>(sceneFile.readText())
                val thumb = decodeThumbnail(artFile)
                val has25D = File(dir, BG_PNG).exists() && File(dir, FG_PNG).exists()
                WigglePresetSummary(
                    id = dir.name,
                    name = scene.name,
                    createdAtMs = scene.createdAtMs,
                    zoneCount = scene.zones.size,
                    has25D = has25D,
                    thumbnail = thumb
                )
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.createdAtMs }
    }

    fun saveCurrentAsPreset(
        context: Context,
        name: String,
        config: ActiveSceneConfig,
        zones: List<WiggleZone>
    ): WigglePresetSummary? {
        val appCtx = context.applicationContext
        val artSrc = ArtworkStorage.getArtworkFile(appCtx)
        if (!artSrc.exists()) return null

        val id = UUID.randomUUID().toString()
        val presetDir = File(presetsRoot(appCtx), id).apply { mkdirs() }

        artSrc.copyTo(File(presetDir, ARTWORK_PNG), overwrite = true)

        val bgSrc = File(appCtx.filesDir, BG_PNG)
        val fgSrc = File(appCtx.filesDir, FG_PNG)
        val has25D = bgSrc.exists() && fgSrc.exists()
        if (has25D) {
            bgSrc.copyTo(File(presetDir, BG_PNG), overwrite = true)
            fgSrc.copyTo(File(presetDir, FG_PNG), overwrite = true)
        }

        val now = System.currentTimeMillis()
        val payload = toArchiveScene(name = name, createdAtMs = now, config = config, zones = zones)
        File(presetDir, SCENE_JSON).writeText(json.encodeToString(payload))

        return WigglePresetSummary(
            id = id,
            name = name,
            createdAtMs = now,
            zoneCount = zones.size,
            has25D = has25D,
            thumbnail = decodeThumbnail(File(presetDir, ARTWORK_PNG))
        )
    }

    fun loadPresetIntoActive(
        context: Context,
        presetId: String,
        currentConfig: ActiveSceneConfig
    ): Pair<ActiveSceneConfig, List<WiggleZone>>? {
        val appCtx = context.applicationContext
        val presetDir = File(presetsRoot(appCtx), presetId)
        val sceneFile = File(presetDir, SCENE_JSON)
        val artFile = File(presetDir, ARTWORK_PNG)
        if (!sceneFile.exists() || !artFile.exists()) return null

        return try {
            val payload = json.decodeFromString<WiggleArchiveScene>(sceneFile.readText())
            artFile.copyTo(ArtworkStorage.getArtworkFile(appCtx), overwrite = true)

            val bgFile = File(presetDir, BG_PNG)
            val fgFile = File(presetDir, FG_PNG)
            if (bgFile.exists() && fgFile.exists()) {
                bgFile.copyTo(File(appCtx.filesDir, BG_PNG), overwrite = true)
                fgFile.copyTo(File(appCtx.filesDir, FG_PNG), overwrite = true)
            } else {
                SceneLayerProcessor.clearSavedLayers(appCtx)
            }

            ArtworkStorage.saveZones(appCtx, payload.zones)
            val restoredConfig = fromArchiveScene(payload, currentConfig)
            ActiveScenePrefs(appCtx).save(restoredConfig)
            restoredConfig to payload.zones
        } catch (_: Exception) {
            null
        }
    }

    fun deletePreset(context: Context, presetId: String) {
        val dir = File(presetsRoot(context), presetId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    fun exportPresetToUri(context: Context, presetId: String, destUri: Uri): Boolean {
        val presetDir = File(presetsRoot(context), presetId)
        if (!presetDir.exists()) return false
        val files = listOf(SCENE_JSON, ARTWORK_PNG, BG_PNG, FG_PNG)
            .map { File(presetDir, it) }
            .filter { it.exists() }
        if (files.isEmpty()) return false

        return try {
            context.contentResolver.openOutputStream(destUri)?.use { os ->
                ZipOutputStream(BufferedOutputStream(os)).use { zos ->
                    files.forEach { file ->
                        zos.putNextEntry(ZipEntry(file.name))
                        FileInputStream(file).use { fis ->
                            fis.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
                }
            } ?: return false
            true
        } catch (_: Exception) {
            false
        }
    }

    fun importWiggleArchive(context: Context, sourceUri: Uri): WigglePresetSummary? {
        val appCtx = context.applicationContext
        val id = UUID.randomUUID().toString()
        val presetDir = File(presetsRoot(appCtx), id).apply { mkdirs() }

        return try {
            context.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val safeName = File(entry.name).name
                        if (safeName in listOf(SCENE_JSON, ARTWORK_PNG, BG_PNG, FG_PNG)) {
                            FileOutputStream(File(presetDir, safeName)).use { out ->
                                zis.copyTo(out)
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: run {
                presetDir.deleteRecursively()
                return null
            }

            val sceneFile = File(presetDir, SCENE_JSON)
            val artFile = File(presetDir, ARTWORK_PNG)
            if (!sceneFile.exists() || !artFile.exists()) {
                presetDir.deleteRecursively()
                return null
            }

            val scene = json.decodeFromString<WiggleArchiveScene>(sceneFile.readText())
            val has25D = File(presetDir, BG_PNG).exists() && File(presetDir, FG_PNG).exists()
            WigglePresetSummary(
                id = id,
                name = scene.name,
                createdAtMs = scene.createdAtMs,
                zoneCount = scene.zones.size,
                has25D = has25D,
                thumbnail = decodeThumbnail(artFile)
            )
        } catch (_: Exception) {
            presetDir.deleteRecursively()
            null
        }
    }

    private fun decodeThumbnail(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 360) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    private fun toArchiveScene(
        name: String,
        createdAtMs: Long,
        config: ActiveSceneConfig,
        zones: List<WiggleZone>
    ): WiggleArchiveScene {
        val p = config.physics
        val d = config.scene25D
        return WiggleArchiveScene(
            name = name,
            createdAtMs = createdAtMs,
            zones = zones,
            fpsModeName = config.fpsMode.name,
            touchRadius = p.touchRadius,
            tapRippleEnabled = p.tapRippleEnabled,
            tapRippleStyleName = p.tapRippleStyle.name,
            tapRippleRadius = p.tapRippleRadius,
            tapRippleStrength = p.tapRippleStrength,
            tapRippleDuration = p.tapRippleDuration,
            chromaticAberrationEnabled = p.chromaticAberrationEnabled,
            chromaticAberrationStrength = p.chromaticAberrationStrength,
            glossIntensity = p.glossIntensity,
            scene25DEnabled = d.enabled,
            parallaxStrength = d.parallaxStrength,
            clockEnabled = d.clockEnabled,
            clockYNorm = d.clockYNorm,
            clockScale = d.clockScale,
            clockFontName = config.clockFontStyle.name,
            clockVisualName = config.clockVisualMode.name
        )
    }

    private fun fromArchiveScene(
        src: WiggleArchiveScene,
        base: ActiveSceneConfig
    ): ActiveSceneConfig {
        val fpsMode = FpsLimitMode.entries.firstOrNull { it.name == src.fpsModeName } ?: base.fpsMode
        val rippleStyle = TapRippleStyle.entries.firstOrNull { it.name == src.tapRippleStyleName }
            ?: TapRippleStyle.JELLY_WAVE
        val clockFont = ClockFontStyle.entries.firstOrNull { it.name == src.clockFontName }
            ?: ClockFontStyle.ROUNDED
        val clockVisual = ClockVisualMode.entries.firstOrNull { it.name == src.clockVisualName }
            ?: ClockVisualMode.GLASS

        return base.copy(
            fpsMode = fpsMode,
            physics = base.physics.copy(
                touchRadius = src.touchRadius,
                tapRippleEnabled = src.tapRippleEnabled,
                tapRippleStyle = rippleStyle,
                tapRippleRadius = src.tapRippleRadius,
                tapRippleStrength = src.tapRippleStrength,
                tapRippleDuration = src.tapRippleDuration,
                chromaticAberrationEnabled = src.chromaticAberrationEnabled,
                chromaticAberrationStrength = src.chromaticAberrationStrength,
                glossIntensity = src.glossIntensity
            ),
            scene25D = Scene25DParams(
                enabled = src.scene25DEnabled,
                parallaxStrength = src.parallaxStrength,
                clockEnabled = src.clockEnabled,
                clockYNorm = src.clockYNorm,
                clockScale = src.clockScale
            ),
            clockFontStyle = clockFont,
            clockVisualMode = clockVisual
        )
    }
}
