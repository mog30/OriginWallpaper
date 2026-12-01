package com.wiggle.layers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

data class Generated25DLayers(
    val background: Bitmap,
    val foreground: Bitmap
)

object SceneLayerProcessor {

    private const val BG_FILE = "layer_bg.png"
    private const val FG_FILE = "layer_fg.png"

    fun hasSavedLayers(context: Context): Boolean {
        val dir = context.applicationContext.filesDir
        return File(dir, BG_FILE).exists() && File(dir, FG_FILE).exists()
    }

    fun loadSavedLayers(context: Context): Generated25DLayers? {
        val dir = context.applicationContext.filesDir
        val bgFile = File(dir, BG_FILE)
        val fgFile = File(dir, FG_FILE)
        if (!bgFile.exists() || !fgFile.exists()) return null
        val bg = BitmapFactory.decodeFile(bgFile.absolutePath) ?: return null
        val fg = BitmapFactory.decodeFile(fgFile.absolutePath) ?: return null
        return Generated25DLayers(background = bg, foreground = fg)
    }

    fun saveLayers(context: Context, layers: Generated25DLayers) {
        val dir = context.applicationContext.filesDir
        FileOutputStream(File(dir, BG_FILE)).use {
            layers.background.compress(Bitmap.CompressFormat.PNG, 95, it)
        }
        FileOutputStream(File(dir, FG_FILE)).use {
            layers.foreground.compress(Bitmap.CompressFormat.PNG, 95, it)
        }
    }

    fun clearSavedLayers(context: Context) {
        val dir = context.applicationContext.filesDir
        File(dir, BG_FILE).delete()
        File(dir, FG_FILE).delete()
    }

    fun generate25DLayers(
        context: Context,
        source: Bitmap,
        onSuccess: (Generated25DLayers) -> Unit,
        onError: (String) -> Unit
    ) {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        val inputImage = InputImage.fromBitmap(source, 0)

        segmenter.process(inputImage)
            .addOnSuccessListener { result ->
                val confMask = result.foregroundConfidenceMask
                if (confMask == null) {
                    segmenter.close()
                    onError("Не удалось выделить передний слой на этом изображении")
                    return@addOnSuccessListener
                }

                val w = source.width
                val h = source.height
                val total = w * h
                val rawAlpha = FloatArray(total)
                var fgCount = 0
                for (i in 0 until min(total, confMask.capacity())) {
                    val a = confMask.get(i).coerceIn(0f, 1f)
                    rawAlpha[i] = a
                    if (a > 0.35f) fgCount++
                }
                segmenter.close()

                if (fgCount < total * 0.01f) {
                    onError("Объект переднего плана слишком мал или не найден")
                    return@addOnSuccessListener
                }

                Thread {
                    val layers = buildLayersInBackground(source, rawAlpha)
                    saveLayers(context, layers)
                    onSuccess(layers)
                }.start()
            }
            .addOnFailureListener { e ->
                segmenter.close()
                onError(e.localizedMessage ?: "Ошибка ML Kit при создании 2.5D-слоёв")
            }
    }

    private fun buildLayersInBackground(source: Bitmap, rawAlpha: FloatArray): Generated25DLayers {
        val w = source.width
        val h = source.height
        val total = w * h
        val srcPixels = IntArray(total)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)

        // 1. Foreground bitmap with soft anti-aliased alpha edge
        val fgPixels = IntArray(total)
        val holeMask = BooleanArray(total)
        for (i in 0 until total) {
            val a = rawAlpha[i]
            val smoothA = ((a - 0.18f) / 0.55f).coerceIn(0f, 1f)
            val alphaByte = (smoothA * 255f).toInt().coerceIn(0, 255)
            fgPixels[i] = (alphaByte shl 24) or (srcPixels[i] and 0x00FFFFFF)
            if (a > 0.18f) {
                holeMask[i] = true
            }
        }

        // Dilate hole mask by 4px so silhouette fringes don't bleed into background
        val dilatedHole = dilateMask(holeMask, w, h, radius = 4)

        // 2. Fast Pull-Push Pyramid Inpainting on background layer
        val bgPixels = inpaintPyramid(srcPixels, dilatedHole, w, h)

        val fgBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(fgPixels, 0, w, 0, 0, w, h)
        }
        val bgBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(bgPixels, 0, w, 0, 0, w, h)
        }
        return Generated25DLayers(background = bgBitmap, foreground = fgBitmap)
    }

    private fun dilateMask(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val temp = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var hit = false
                for (dx in -radius..radius) {
                    val nx = (x + dx).coerceIn(0, w - 1)
                    if (mask[row + nx]) {
                        hit = true
                        break
                    }
                }
                temp[row + x] = hit
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var hit = false
                for (dy in -radius..radius) {
                    val ny = (y + dy).coerceIn(0, h - 1)
                    if (temp[ny * w + x]) {
                        hit = true
                        break
                    }
                }
                out[row + x] = hit
            }
        }
        return out
    }

    /**
     * Multi-scale pull-push inpainting: downsamples valid background pixels
     * until holes close, then smoothly propagates color back up to full resolution.
     */
    private fun inpaintPyramid(
        srcPixels: IntArray,
        holeMask: BooleanArray,
        w: Int,
        h: Int
    ): IntArray {
        data class Level(
            val w: Int,
            val h: Int,
            val r: FloatArray,
            val g: FloatArray,
            val b: FloatArray,
            val valid: FloatArray
        )

        val levels = ArrayList<Level>()
        val total = w * h
        val r0 = FloatArray(total)
        val g0 = FloatArray(total)
        val b0 = FloatArray(total)
        val v0 = FloatArray(total)

        for (i in 0 until total) {
            if (!holeMask[i]) {
                val p = srcPixels[i]
                r0[i] = ((p ushr 16) and 0xFF).toFloat()
                g0[i] = ((p ushr 8) and 0xFF).toFloat()
                b0[i] = (p and 0xFF).toFloat()
                v0[i] = 1f
            }
        }
        var cur = Level(w, h, r0, g0, b0, v0)
        levels.add(cur)

        // Pull phase (downsample 2x)
        while (cur.w > 2 && cur.h > 2) {
            val nw = max(1, cur.w / 2)
            val nh = max(1, cur.h / 2)
            val nr = FloatArray(nw * nh)
            val ng = FloatArray(nw * nh)
            val nb = FloatArray(nw * nh)
            val nv = FloatArray(nw * nh)

            for (y in 0 until nh) {
                val sy0 = min(cur.h - 1, y * 2)
                val sy1 = min(cur.h - 1, sy0 + 1)
                for (x in 0 until nw) {
                    val sx0 = min(cur.w - 1, x * 2)
                    val sx1 = min(cur.w - 1, sx0 + 1)

                    var sumR = 0f
                    var sumG = 0f
                    var sumB = 0f
                    var sumW = 0f

                    val idxList = intArrayOf(
                        sy0 * cur.w + sx0,
                        sy0 * cur.w + sx1,
                        sy1 * cur.w + sx0,
                        sy1 * cur.w + sx1
                    )
                    for (idx in idxList) {
                        val wt = cur.valid[idx]
                        if (wt > 0f) {
                            sumR += cur.r[idx] * wt
                            sumG += cur.g[idx] * wt
                            sumB += cur.b[idx] * wt
                            sumW += wt
                        }
                    }

                    val outIdx = y * nw + x
                    if (sumW > 0f) {
                        nr[outIdx] = sumR / sumW
                        ng[outIdx] = sumG / sumW
                        nb[outIdx] = sumB / sumW
                        nv[outIdx] = 1f
                    }
                }
            }

            cur = Level(nw, nh, nr, ng, nb, nv)
            levels.add(cur)
        }

        // Push phase (upsample and fill missing holes smoothly)
        for (lvlIdx in levels.size - 2 downTo 0) {
            val fine = levels[lvlIdx]
            val coarse = levels[lvlIdx + 1]
            for (y in 0 until fine.h) {
                val fy = (y.toFloat() / max(1, fine.h)) * (coarse.h - 1)
                val cy0 = fy.toInt().coerceIn(0, coarse.h - 1)
                val cy1 = min(coarse.h - 1, cy0 + 1)
                val ty = fy - cy0

                for (x in 0 until fine.w) {
                    val i = y * fine.w + x
                    if (fine.valid[i] > 0.5f) continue

                    val fx = (x.toFloat() / max(1, fine.w)) * (coarse.w - 1)
                    val cx0 = fx.toInt().coerceIn(0, coarse.w - 1)
                    val cx1 = min(coarse.w - 1, cx0 + 1)
                    val tx = fx - cx0

                    val c00 = cy0 * coarse.w + cx0
                    val c10 = cy0 * coarse.w + cx1
                    val c01 = cy1 * coarse.w + cx0
                    val c11 = cy1 * coarse.w + cx1

                    val w00 = (1f - tx) * (1f - ty) * coarse.valid[c00]
                    val w10 = tx * (1f - ty) * coarse.valid[c10]
                    val w01 = (1f - tx) * ty * coarse.valid[c01]
                    val w11 = tx * ty * coarse.valid[c11]
                    val wSum = w00 + w10 + w01 + w11

                    if (wSum > 0.0001f) {
                        fine.r[i] =
                            (coarse.r[c00] * w00 + coarse.r[c10] * w10 + coarse.r[c01] * w01 + coarse.r[c11] * w11) / wSum
                        fine.g[i] =
                            (coarse.g[c00] * w00 + coarse.g[c10] * w10 + coarse.g[c01] * w01 + coarse.g[c11] * w11) / wSum
                        fine.b[i] =
                            (coarse.b[c00] * w00 + coarse.b[c10] * w10 + coarse.b[c01] * w01 + coarse.b[c11] * w11) / wSum
                        fine.valid[i] = 1f
                    }
                }
            }
        }

        // Write final background pixels
        val out = IntArray(total)
        val top = levels[0]
        for (i in 0 until total) {
            if (!holeMask[i]) {
                out[i] = srcPixels[i]
            } else {
                val rr = top.r[i].toInt().coerceIn(0, 255)
                val gg = top.g[i].toInt().coerceIn(0, 255)
                val bb = top.b[i].toInt().coerceIn(0, 255)
                out[i] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return out
    }
}
