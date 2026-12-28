package com.asiman.kudryashkacam.enhance

import android.graphics.Bitmap
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Real multi-frame merge used for HDR bracket and night stack.
 *
 * 1. Each frame is aligned to the reference using normalized edge-map correlation
 *    (exposure invariant, so -1.5 EV and +1.5 EV frames still align).
 * 2. Frames are merged at a capped working resolution (long edge <= 2304 px).
 *    HDR uses well-exposedness weights; night stack averages frames and suppresses
 *    blown highlights. Result is later sharpened and graded by the GL pipeline.
 */
object MultiFrameEnhancer {
    private const val WORK_MAX_EDGE = 2304
    private const val THUMB_EDGE = 192
    private const val SEARCH_RADIUS = 8

    data class Result(val bitmap: Bitmap, val framesUsed: Int, val shiftsX: IntArray, val shiftsY: IntArray)

    fun mergeFiles(paths: List<String>, hdr: Boolean): Result {
        require(paths.isNotEmpty()) { "Нет кадров для объединения" }
        if (paths.size == 1) {
            val bmp = BitmapUtils.decodeUpright(paths[0], WORK_MAX_EDGE)
                ?: throw IllegalStateException("Не удалось декодировать кадр")
            return Result(bmp, 1, intArrayOf(0), intArrayOf(0))
        }

        val thumbs = ArrayList<Bitmap?>()
        val ref = BitmapUtils.decodeUpright(paths[0], WORK_MAX_EDGE)
            ?: throw IllegalStateException("Не удалось декодировать опорный кадр")
        val w = ref.width
        val h = ref.height
        val tw: Int
        val th: Int
        var refThumb = BitmapUtils.decodeUpright(paths[0], THUMB_EDGE) ?: ref.copy(Bitmap.Config.ARGB_8888, false)
        if (max(refThumb.width, refThumb.height) > THUMB_EDGE) {
            refThumb = BitmapUtils.fitInside(refThumb, THUMB_EDGE)
        }
        tw = refThumb.width
        th = refThumb.height
        val refEdges = edgeMap(refThumb)
        refThumb.recycle()

        val shiftsX = IntArray(paths.size)
        val shiftsY = IntArray(paths.size)
        for (i in 1 until paths.size) {
            val t0 = BitmapUtils.decodeUpright(paths[i], THUMB_EDGE)
            if (t0 == null) {
                thumbs.add(null)
                continue
            }
            val t = if (t0.width == tw && t0.height == th) t0 else BitmapUtils.resample(t0, tw, th).also { if (it !== t0) t0.recycle() }
            val fm = edgeMap(t)
            t.recycle()
            val (dxT, dyT) = estimateShift(refEdges, fm, tw, th)
            shiftsX[i] = (dxT * w / tw.toFloat()).toInt()
            shiftsY[i] = (dyT * h / th.toFloat()).toInt()
        }

        val count = w * h
        val accR = FloatArray(count)
        val accG = FloatArray(count)
        val accB = FloatArray(count)
        val accW = FloatArray(count)
        val pixels = IntArray(count)

        fun addFrame(bitmap: Bitmap, shiftX: Int, shiftY: Int) {
            val frame = if (bitmap.width == w && bitmap.height == h) bitmap else BitmapUtils.resample(bitmap, w, h)
            frame.getPixels(pixels, 0, w, 0, 0, w, h)
            for (y in 0 until h) {
                val sy = (y + shiftY).coerceIn(0, h - 1)
                val srcRow = sy * w
                val dstRow = y * w
                for (x in 0 until w) {
                    val sx = (x + shiftX).coerceIn(0, w - 1)
                    val c = pixels[srcRow + sx]
                    val r = ((c ushr 16) and 0xFF) / 255f
                    val g = ((c ushr 8) and 0xFF) / 255f
                    val b = (c and 0xFF) / 255f
                    val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val weight = if (hdr) {
                        val d = l - 0.5f
                        exp(-(d * d) / (2f * 0.24f * 0.24f)) + 0.012f
                    } else {
                        if (l > 0.955f) 0.03f else 1f
                    }
                    val idx = dstRow + x
                    accR[idx] += r * weight
                    accG[idx] += g * weight
                    accB[idx] += b * weight
                    accW[idx] += weight
                }
            }
            if (frame !== bitmap) frame.recycle()
        }

        addFrame(ref, 0, 0)
        ref.recycle()
        var used = 1
        for (i in 1 until paths.size) {
            val frame = BitmapUtils.decodeUpright(paths[i], WORK_MAX_EDGE) ?: continue
            addFrame(frame, shiftsX[i], shiftsY[i])
            frame.recycle()
            used++
        }

        val out = IntArray(count)
        for (i in 0 until count) {
            val ww = if (accW[i] > 1e-6f) accW[i] else 1f
            val r = (accR[i] / ww * 255f + 0.5f).toInt().coerceIn(0, 255)
            val g = (accG[i] / ww * 255f + 0.5f).toInt().coerceIn(0, 255)
            val b = (accB[i] / ww * 255f + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return Result(result, used, shiftsX, shiftsY)
    }

    private fun estimateShift(refEdges: FloatArray, frameEdges: FloatArray, w: Int, h: Int): Pair<Int, Int> {
        var bestDx = 0
        var bestDy = 0
        var bestCost = Float.MAX_VALUE
        val marginX = SEARCH_RADIUS
        val marginY = SEARCH_RADIUS
        if (w <= marginX * 2 + 2 || h <= marginY * 2 + 2) return 0 to 0

        var meanRef = 0f
        var meanFrame = 0f
        var samples = 0
        for (y in marginY until h - marginY step 2) {
            for (x in marginX until w - marginX step 2) {
                meanRef += refEdges[y * w + x]
                meanFrame += frameEdges[y * w + x]
                samples++
            }
        }
        if (samples == 0) return 0 to 0
        meanRef = max(meanRef / samples, 0.004f)
        meanFrame = max(meanFrame / samples, 0.004f)

        for (dy in -SEARCH_RADIUS..SEARCH_RADIUS) {
            for (dx in -SEARCH_RADIUS..SEARCH_RADIUS) {
                var cost = 0f
                var n = 0
                for (y in marginY until h - marginY step 2) {
                    val fy = y + dy
                    if (fy < 0 || fy >= h) continue
                    for (x in marginX until w - marginX step 2) {
                        val fx = x + dx
                        if (fx < 0 || fx >= w) continue
                        val a = refEdges[y * w + x] / meanRef
                        val b = frameEdges[fy * w + fx] / meanFrame
                        cost += min(abs(a - b), 4f)
                        n++
                    }
                }
                if (n > 0) {
                    cost /= n
                    // Small preference for zero shift when the scene has no texture.
                    cost += 0.0002f * (abs(dx) + abs(dy))
                    if (cost < bestCost) {
                        bestCost = cost
                        bestDx = dx
                        bestDy = dy
                    }
                }
            }
        }
        return bestDx to bestDy
    }

    private fun edgeMap(bitmap: Bitmap): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        val gray = FloatArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            gray[i] = (0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
        }
        val edges = FloatArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val gx = gray[i + 1] - gray[i - 1]
                val gy = gray[i + w] - gray[i - w]
                edges[i] = sqrt(gx * gx + gy * gy)
            }
        }
        return edges
    }
}
