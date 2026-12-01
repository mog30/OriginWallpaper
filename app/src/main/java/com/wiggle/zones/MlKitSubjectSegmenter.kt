package com.wiggle.zones

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions

class MlKitSubjectSegmenter {

    private val subjectResultOptions = SubjectSegmenterOptions.SubjectResultOptions.Builder()
        .enableConfidenceMask()
        .build()

    private val options = SubjectSegmenterOptions.Builder()
        .enableForegroundConfidenceMask()
        .enableMultipleSubjects(subjectResultOptions)
        .build()

    private val segmenter = SubjectSegmentation.getClient(options)

    fun segmentAtTap(
        bitmap: Bitmap,
        normTapX: Float,
        normTapY: Float,
        viewAspect: Float,
        maskWidth: Int,
        maskHeight: Int,
        onSuccess: (ByteArray) -> Unit,
        onError: (String) -> Unit
    ) {
        val imgW = bitmap.width
        val imgH = bitmap.height
        if (imgW <= 0 || imgH <= 0) {
            onError("Некорректный размер изображения")
            return
        }

        val safeViewAspect = if (viewAspect > 0.05f) viewAspect else 2.0f
        val bitmapAspect = imgH.toFloat() / imgW.toFloat()
        val uScale: Float
        val vScale: Float
        if (bitmapAspect > safeViewAspect) {
            uScale = 1f
            vScale = safeViewAspect / bitmapAspect
        } else {
            uScale = bitmapAspect / safeViewAspect
            vScale = 1f
        }
        val uOffset = (1f - uScale) * 0.5f
        val vOffset = (1f - vScale) * 0.5f

        val bmpNormX = (uOffset + normTapX * uScale).coerceIn(0f, 1f)
        val bmpNormY = (vOffset + normTapY * vScale).coerceIn(0f, 1f)
        val tapPx = (bmpNormX * imgW).toInt().coerceIn(0, imgW - 1)
        val tapPy = (bmpNormY * imgH).toInt().coerceIn(0, imgH - 1)

        val inputImage = InputImage.fromBitmap(bitmap, 0)

        segmenter.process(inputImage)
            .addOnSuccessListener { result ->
                // 1. Check individually detected subjects under the tap point
                for (subject in result.subjects) {
                    val sx = subject.startX
                    val sy = subject.startY
                    val sw = subject.width
                    val sh = subject.height
                    if (tapPx in sx until (sx + sw) && tapPy in sy until (sy + sh)) {
                        val conf = subject.confidenceMask ?: continue
                        val localIdx = (tapPy - sy) * sw + (tapPx - sx)
                        if (localIdx in 0 until conf.capacity() && conf.get(localIdx) >= 0.45f) {
                            val outMask = ByteArray(maskWidth * maskHeight)
                            for (my in 0 until maskHeight) {
                                val screenV = (my + 0.5f) / maskHeight.toFloat()
                                val iy = ((vOffset + screenV * vScale) * imgH).toInt().coerceIn(0, imgH - 1)
                                if (iy < sy || iy >= sy + sh) continue
                                for (mx in 0 until maskWidth) {
                                    val screenU = (mx + 0.5f) / maskWidth.toFloat()
                                    val ix = ((uOffset + screenU * uScale) * imgW).toInt().coerceIn(0, imgW - 1)
                                    if (ix < sx || ix >= sx + sw) continue
                                    val sIdx = (iy - sy) * sw + (ix - sx)
                                    val c = conf.get(sIdx)
                                    outMask[my * maskWidth + mx] = if (c >= 0.5f) 255.toByte() else 0.toByte()
                                }
                            }
                            onSuccess(outMask)
                            return@addOnSuccessListener
                        }
                    }
                }

                // 2. Fallback to combined foreground confidence mask
                val fgMask = result.foregroundConfidenceMask
                if (fgMask == null) {
                    onError("Объект в этой точке не найден")
                    return@addOnSuccessListener
                }

                val tapFgIdx = tapPy * imgW + tapPx
                val tapConfidence = if (tapFgIdx in 0 until fgMask.capacity()) fgMask.get(tapFgIdx) else 0f
                if (tapConfidence < 0.35f && result.subjects.isEmpty()) {
                    onError("Тапни прямо по объекту, чтобы ML Kit его выделил")
                    return@addOnSuccessListener
                }

                val outMask = ByteArray(maskWidth * maskHeight)
                for (my in 0 until maskHeight) {
                    val screenV = (my + 0.5f) / maskHeight.toFloat()
                    val iy = ((vOffset + screenV * vScale) * imgH).toInt().coerceIn(0, imgH - 1)
                    for (mx in 0 until maskWidth) {
                        val screenU = (mx + 0.5f) / maskWidth.toFloat()
                        val ix = ((uOffset + screenU * uScale) * imgW).toInt().coerceIn(0, imgW - 1)
                        val c = fgMask.get(iy * imgW + ix)
                        outMask[my * maskWidth + mx] = if (c >= 0.5f) 255.toByte() else 0.toByte()
                    }
                }
                onSuccess(outMask)
            }
            .addOnFailureListener { e ->
                onError(e.localizedMessage ?: "Ошибка ML Kit (модель может ещё скачиваться)")
            }
    }

    fun release() {
        segmenter.close()
    }
}
