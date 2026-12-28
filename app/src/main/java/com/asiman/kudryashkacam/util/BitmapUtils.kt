package com.asiman.kudryashkacam.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.asiman.kudryashkacam.data.PhotoFormat
import com.asiman.kudryashkacam.data.WatermarkCorner
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

object BitmapUtils {

    fun decodeUpright(path: String, maxDim: Int? = null): Bitmap? {
        val file = File(path)
        if (!file.isFile) return null
        val orientation = runCatching { ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        if (maxDim != null) {
            var longEdge = max(bounds.outWidth, bounds.outHeight)
            while (longEdge / (sample * 2) >= maxDim) sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(path, opts) ?: return null
        return applyOrientation(decoded, orientation)
    }

    fun decodeUpright(context: Context, uri: Uri, maxDim: Int? = null): Bitmap? {
        if (uri.scheme == "file") return decodeUpright(uri.path ?: return null, maxDim)
        val resolver = context.contentResolver
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { ins ->
                ExifInterface(ins).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = if (maxDim != null && bounds.outWidth > 0 && bounds.outHeight > 0) {
            var s = 1
            var longEdge = max(bounds.outWidth, bounds.outHeight)
            while (longEdge / (s * 2) >= maxDim) s *= 2
            s
        } else 1
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        return applyOrientation(decoded, orientation)
    }

    private fun applyOrientation(src: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return src
        }
        return try {
            val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
            if (out !== src) src.recycle()
            out
        } catch (_: OutOfMemoryError) {
            src
        }
    }

    fun resample(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val w = targetW.coerceAtLeast(1)
        val h = targetH.coerceAtLeast(1)
        if (src.width == w && src.height == h) return src.copy(Bitmap.Config.ARGB_8888, false)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    fun fitInside(src: Bitmap, maxLongEdge: Int): Bitmap {
        val longEdge = max(src.width, src.height)
        if (longEdge <= maxLongEdge) return src
        val scale = maxLongEdge.toFloat() / longEdge
        return resample(src, max(1, (src.width * scale).toInt()), max(1, (src.height * scale).toInt()))
    }

    fun copyForRecycle(src: Bitmap): Bitmap = src.copy(Bitmap.Config.ARGB_8888, false)

    /**
     * Fast unsharp mask (5-tap blur) for gently recovering edge contrast after
     * resampling or multi-frame averaging. [amount] around 0.2…0.8 is typical.
     */
    fun unsharpMask(src: Bitmap, amount: Float): Bitmap {
        if (amount <= 0.001f) return src.copy(Bitmap.Config.ARGB_8888, false)
        val w = src.width
        val h = src.height
        val input = IntArray(w * h)
        src.getPixels(input, 0, w, 0, 0, w, h)
        val output = IntArray(w * h)
        val k = amount.coerceIn(0f, 1.5f)
        for (y in 0 until h) {
            val yUp = if (y > 0) y - 1 else y
            val yDn = if (y < h - 1) y + 1 else y
            for (x in 0 until w) {
                val xL = if (x > 0) x - 1 else x
                val xR = if (x < w - 1) x + 1 else x
                val c = input[y * w + x]
                val l = input[y * w + xL]
                val r = input[y * w + xR]
                val u = input[yUp * w + x]
                val d = input[yDn * w + x]
                val sr = 4 * ((c ushr 16) and 0xFF) + ((l ushr 16) and 0xFF) + ((r ushr 16) and 0xFF) + ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)
                val sg = 4 * ((c ushr 8) and 0xFF) + ((l ushr 8) and 0xFF) + ((r ushr 8) and 0xFF) + ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)
                val sb = 4 * (c and 0xFF) + (l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF
                val nr = (cr + (cr - sr / 8f) * k).toInt().coerceIn(0, 255)
                val ng = (cg + (cg - sg / 8f) * k).toInt().coerceIn(0, 255)
                val nb = (cb + (cb - sb / 8f) * k).toInt().coerceIn(0, 255)
                output[y * w + x] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(output, 0, w, 0, 0, w, h)
        return result
    }

    /**
     * Draws the optional KudryashkaCam signature. Disabled by default in settings.
     */
    fun applyWatermark(src: Bitmap, corner: WatermarkCorner): Bitmap {
        val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)
        val w = mutable.width.toFloat()
        val h = mutable.height.toFloat()
        val titleSize = (min(w, h) * 0.034f).coerceIn(20f, 96f)
        val subSize = titleSize * 0.56f
        val pad = titleSize * 0.62f
        val gap = titleSize * 0.10f
        val margin = min(w, h) * 0.028f

        val title = "KudryashkaCam"
        val subtitle = "@asiman_dev  ·  @asiman_developer  ·  @asiman.dev"
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 250, 250)
            textSize = titleSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(titleSize * 0.10f, 0f, titleSize * 0.04f, 0xAA000000.toInt())
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(246, 196, 83)
            textSize = subSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val titleWidth = titlePaint.measureText(title)
        val subWidth = subPaint.measureText(subtitle)
        val boxW = max(titleWidth, subWidth) + pad * 2f
        val boxH = titleSize + subSize + gap + pad * 1.55f
        val left = if (corner == WatermarkCorner.BOTTOM_LEFT) margin else w - margin - boxW
        val top = h - margin - boxH
        val rect = RectF(left, top, left + boxW, top + boxH)

        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C050608.toInt() }
        canvas.drawRoundRect(rect, boxH * 0.28f, boxH * 0.28f, boxPaint)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = titleSize * 0.045f
            color = 0x66F6C453
        }
        canvas.drawRoundRect(rect, boxH * 0.28f, boxH * 0.28f, stroke)
        titlePaint.setShadowLayer(0f, 0f, 0f, 0)
        canvas.drawText(title, left + pad, top + pad * 0.72f + titleSize * 0.82f, titlePaint)
        canvas.drawText(subtitle, left + pad, top + pad * 0.72f + titleSize * 0.95f + subSize, subPaint)
        return mutable
    }

    fun encode(bitmap: Bitmap, format: PhotoFormat, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val q = quality.coerceIn(1, 100)
        when (format) {
            PhotoFormat.JPEG -> if (!bitmap.compress(Bitmap.CompressFormat.JPEG, q, out)) {
                throw IllegalStateException("JPEG-кодирование не удалось")
            }
            PhotoFormat.PNG -> if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw IllegalStateException("PNG-кодирование не удалось")
            }
            PhotoFormat.HEIC -> {
                if (!heicSupported()) {
                    throw IllegalStateException("HEIC-кодирование доступно на Android 12+ (HeifWriter). Выберите JPEG или PNG")
                }
                return encodeHeic(bitmap, q)
            }
        }
        return out.toByteArray()
    }

    fun heicSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun encodeHeic(bitmap: Bitmap, quality: Int): ByteArray {
        if (!heicSupported()) throw IllegalStateException("HEIC-кодирование доступно на Android 12+")
        val tmp = File.createTempFile("kud_heic_", ".heic")
        try {
            val writer = androidx.heifwriter.HeifWriter.Builder(tmp.absolutePath, bitmap.width, bitmap.height, androidx.heifwriter.HeifWriter.INPUT_MODE_BITMAP)
                .setQuality(quality.coerceIn(1, 100))
                .build()
            writer.start()
            writer.addBitmap(bitmap)
            writer.stop(10_000L)
            if (!tmp.isFile || tmp.length() == 0L) throw IllegalStateException("HEIC-файл пуст")
            return tmp.readBytes()
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Устройство не поддерживает HEIC-кодирование: ${e.message ?: "ошибка кодека"}")
        } finally {
            runCatching { tmp.delete() }
        }
    }

    fun timestampName(prefix: String = "KUD"): String {
        val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", java.util.Locale.US)
        return "${prefix}_${sdf.format(java.util.Date())}"
    }
}
