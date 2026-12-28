package com.asiman.kudryashkacam.enhance

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/**
 * Portrait bokeh baked after capture using ML Kit selfie segmentation.
 * The mask is used to composite a strongly downsampled (smoothed) background
 * behind the subject. No bokeh is added when no person is detected.
 */
object PortraitProcessor {

    suspend fun applyBokeh(source: Bitmap, strengthPercent: Int): Bitmap {
        if (strengthPercent <= 0) return source.copy(Bitmap.Config.ARGB_8888, false)
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        val input = InputImage.fromBitmap(source, 0)
        return suspendCancellableCoroutine { cont ->
            segmenter.process(input)
                .addOnSuccessListener { mask ->
                    val result = runCatching { compose(source, mask, strengthPercent) }
                    runCatching { segmenter.close() }
                    result.onSuccess { cont.resume(it) }
                        .onFailure { cont.resumeWithException(it) }
                }
                .addOnFailureListener { e ->
                    runCatching { segmenter.close() }
                    cont.resumeWithException(e)
                }
        }
    }

    private fun compose(source: Bitmap, mask: SegmentationMask, strengthPercent: Int): Bitmap {
        val w = source.width
        val h = source.height
        val maskW = mask.width
        val maskH = mask.height
        val buffer: ByteBuffer = mask.buffer
        buffer.order(ByteOrder.nativeOrder())
        val dup = buffer.duplicate()
        dup.position(0)
        val floats = dup.asFloatBuffer()
        val maskValues = FloatArray(maskW * maskH)
        floats.get(maskValues)

        var sum = 0f
        for (v in maskValues) sum += v.coerceIn(0f, 1f)
        val mean = sum / maskValues.size.coerceAtLeast(1)
        if (mean < 0.012f) {
            // No subject in frame: keep the original instead of blurring the whole photo.
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        // Smooth background: downsample heavily, then scale back with bilinear filtering.
        val factor = when {
            strengthPercent >= 80 -> 18
            strengthPercent >= 55 -> 14
            strengthPercent >= 30 -> 10
            else -> 7
        }
        val sw = max(2, w / factor)
        val sh = max(2, h / factor)
        val tiny = Bitmap.createScaledBitmap(source, sw, sh, true)
        val blurred = Bitmap.createScaledBitmap(tiny, w, h, true)
        if (tiny !== blurred) tiny.recycle()

        val fgPx = IntArray(w * h)
        val bgPx = IntArray(w * h)
        source.getPixels(fgPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bgPx, 0, w, 0, 0, w, h)
        blurred.recycle()

        val strength = (strengthPercent / 100f).coerceIn(0f, 1f)
        val out = IntArray(w * h)
        val scaleX = maskW.toFloat() / w
        val scaleY = maskH.toFloat() / h
        for (y in 0 until h) {
            val my = min(maskH - 1, (y * scaleY).toInt())
            val mRow = my * maskW
            val row = y * w
            for (x in 0 until w) {
                val mx = min(maskW - 1, (x * scaleX).toInt())
                val m = maskValues[mRow + mx].coerceIn(0f, 1f)
                // Soft edge around the 0.35…0.7 confidence range.
                var t = ((m - 0.32f) / 0.40f).coerceIn(0f, 1f)
                t = t * t * (3f - 2f * t)
                val bgWeight = (1f - t) * strength
                val fg = fgPx[row + x]
                val bg = bgPx[row + x]
                val fr = (fg ushr 16) and 0xFF
                val fgc = (fg ushr 8) and 0xFF
                val fb = fg and 0xFF
                val br = (bg ushr 16) and 0xFF
                val bgc = (bg ushr 8) and 0xFF
                val bb = bg and 0xFF
                val r = (fr * (1f - bgWeight) + br * bgWeight + 0.5f).toInt().coerceIn(0, 255)
                val g = (fgc * (1f - bgWeight) + bgc * bgWeight + 0.5f).toInt().coerceIn(0, 255)
                val b = (fb * (1f - bgWeight) + bb * bgWeight + 0.5f).toInt().coerceIn(0, 255)
                out[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }
}
