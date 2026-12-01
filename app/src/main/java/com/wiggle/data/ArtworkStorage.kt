package com.wiggle.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.wiggle.zones.WiggleZone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object ArtworkStorage {

    private const val ARTWORK_FILENAME = "active_artwork.png"
    private const val ZONES_FILENAME = "active_zones.json"
    private const val MAX_DECODE_DIM = 2048

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getArtworkFile(context: Context): File =
        File(context.applicationContext.filesDir, ARTWORK_FILENAME)

    fun hasArtwork(context: Context): Boolean =
        getArtworkFile(context).exists()

    fun loadActiveArtwork(context: Context): Bitmap? {
        val file = getArtworkFile(context)
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.absolutePath)
    }

    fun importArtworkFromUri(context: Context, uri: Uri): Bitmap? {
        val appCtx = context.applicationContext
        val decoded = decodeScaledBitmap(appCtx, uri) ?: return null
        val outFile = getArtworkFile(appCtx)
        FileOutputStream(outFile).use { out ->
            decoded.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        return decoded
    }

    fun saveZones(context: Context, zones: List<WiggleZone>) {
        val file = File(context.applicationContext.filesDir, ZONES_FILENAME)
        file.writeText(json.encodeToString(zones))
    }

    fun loadZones(context: Context): List<WiggleZone> {
        val file = File(context.applicationContext.filesDir, ZONES_FILENAME)
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString<List<WiggleZone>>(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > MAX_DECODE_DIM) {
                        val scale = MAX_DECODE_DIM.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            max(1, (w * scale).toInt()),
                            max(1, (h * scale).toInt())
                        )
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sampleSize = 1
                var longest = max(bounds.outWidth, bounds.outHeight)
                while (longest / sampleSize > MAX_DECODE_DIM) {
                    sampleSize *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
