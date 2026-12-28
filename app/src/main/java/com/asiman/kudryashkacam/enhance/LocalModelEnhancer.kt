package com.asiman.kudryashkacam.enhance

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import com.asiman.kudryashkacam.data.AiEnhanceMode
import com.asiman.kudryashkacam.data.LocalEngine
import com.asiman.kudryashkacam.util.BitmapUtils
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

data class LocalEnhanceResult(
    val bitmap: Bitmap,
    val engine: String,
    val modelName: String,
    val tiles: Int,
    val modelScale: Float,
    val outputWidth: Int,
    val outputHeight: Int,
    val note: String
)

/**
 * Offline super-resolution / restoration with a user-supplied .tflite or .onnx model.
 *
 * Supports RGB image-to-image models with NCHW or NHWC input/output, float32 or uint8
 * TFLite input, static or dynamic spatial dimensions. The photo is split into overlapping
 * tiles, every tile runs through the model, and results are blended with a Hann window.
 * Output is capped at 3072 px on the long edge to stay inside phone memory limits.
 */
object LocalModelEnhancer {
    private const val MAX_OUTPUT_EDGE = 3072

    fun enhance(
        source: Bitmap,
        modelPath: String,
        localEngine: LocalEngine,
        mode: AiEnhanceMode,
        requestedScale: Int,
        tileSize: Int,
        overlap: Int,
        onProgress: ((Float) -> Unit)? = null
    ): LocalEnhanceResult {
        val file = File(modelPath)
        if (!file.isFile) throw IllegalStateException("Файл модели не найден: $modelPath")
        val runner = createRunner(file, localEngine)
        var tempWork: Bitmap? = null
        try {
            val inW: Int
            val inH: Int
            if (runner.fixedInW > 0) {
                inW = runner.fixedInW
                inH = if (runner.fixedInH > 0) runner.fixedInH else inW
            } else {
                val t = ((tileSize + 7) / 8 * 8).coerceIn(64, 512)
                inW = t
                inH = if (runner.fixedInH > 0) runner.fixedInH else t
            }

            var outW: Int
            var outH: Int
            val probed = runner.probeOutputSize(inW, inH)
            if (probed != null) {
                outW = probed.first
                outH = probed.second
            } else {
                val dummy = FloatArray(inW * inH * 3) { 0.5f }
                runner.run(dummy, inW, inH)
                outW = runner.lastOutW
                outH = runner.lastOutH
            }
            if (outW <= 0 || outH <= 0) throw IllegalStateException("Модель вернула некорректный размер выхода ${outW}×$outH")
            val scaleX = outW.toFloat() / inW
            val scaleY = outH.toFloat() / inH

            val projectedLong = max(source.width * scaleX, source.height * scaleY)
            var factor = 1f
            if (projectedLong > MAX_OUTPUT_EDGE) factor = MAX_OUTPUT_EDGE / projectedLong
            var workW = max(inW, (source.width * factor).roundToInt())
            var workH = max(inH, (source.height * factor).roundToInt())
            // Do not exceed the cap after enforcing the minimum tile size.
            val projected2 = max(workW * scaleX, workH * scaleY)
            if (projected2 > MAX_OUTPUT_EDGE) {
                val f2 = MAX_OUTPUT_EDGE / projected2
                if (workW * f2 >= inW && workH * f2 >= inH) {
                    workW = max(inW, (workW * f2).roundToInt())
                    workH = max(inH, (workH * f2).roundToInt())
                }
            }
            val work: Bitmap
            if (workW != source.width || workH != source.height) {
                tempWork = BitmapUtils.resample(source, workW, workH)
                work = tempWork
            } else {
                work = source
            }
            val finalW = (workW * scaleX).roundToInt().coerceIn(1, MAX_OUTPUT_EDGE)
            val finalH = (workH * scaleY).roundToInt().coerceIn(1, MAX_OUTPUT_EDGE)

            val overlapPx = overlap.coerceIn(0, minOf(48, inW / 3, inH / 3))
            val strideX = max(8, inW - overlapPx * 2)
            val strideY = max(8, inH - overlapPx * 2)
            val xs = tileStarts(workW, inW, strideX)
            val ys = tileStarts(workH, inH, strideY)
            val totalTiles = xs.size * ys.size

            val accum = FloatArray(finalW * finalH * 3)
            val weights = FloatArray(finalW * finalH)
            val srcPixels = IntArray(workW * workH)
            work.getPixels(srcPixels, 0, workW, 0, 0, workW, workH)
            val tile = FloatArray(inW * inH * 3)
            val winX = FloatArray(outW) { dx -> (0.06 + 0.94 * sin(PI * (dx + 0.5) / outW).let { it * it }).toFloat() }
            val winY = FloatArray(outH) { dy -> (0.06 + 0.94 * sin(PI * (dy + 0.5) / outH).let { it * it }).toFloat() }

            var done = 0
            for (ty in ys) {
                for (tx in xs) {
                    var ti = 0
                    for (y in 0 until inH) {
                        val sy = (ty + y).coerceIn(0, workH - 1)
                        val row = sy * workW
                        for (x in 0 until inW) {
                            val sx = (tx + x).coerceIn(0, workW - 1)
                            val c = srcPixels[row + sx]
                            tile[ti++] = ((c ushr 16) and 0xFF) / 255f
                            tile[ti++] = ((c ushr 8) and 0xFF) / 255f
                            tile[ti++] = (c and 0xFF) / 255f
                        }
                    }
                    val tileOut = runner.run(tile, inW, inH)
                    if (runner.lastOutW != outW || runner.lastOutH != outH) {
                        throw IllegalStateException("Модель вернула непредсказуемый размер ${runner.lastOutW}×${runner.lastOutH}, ожидалось ${outW}×${outH}")
                    }
                    val destStartX = (tx * scaleX).roundToInt()
                    val destStartY = (ty * scaleY).roundToInt()
                    for (dy in 0 until outH) {
                        val destY = destStartY + dy
                        if (destY < 0 || destY >= finalH) continue
                        val wy = winY[dy]
                        val outRow = dy * outW * 3
                        val dstRow = destY * finalW
                        for (dx in 0 until outW) {
                            val destX = destStartX + dx
                            if (destX < 0 || destX >= finalW) continue
                            val w = wy * winX[dx]
                            val oi = outRow + dx * 3
                            val di = dstRow + destX
                            val ai = di * 3
                            accum[ai] += tileOut[oi] * w
                            accum[ai + 1] += tileOut[oi + 1] * w
                            accum[ai + 2] += tileOut[oi + 2] * w
                            weights[di] += w
                        }
                    }
                    done++
                    onProgress?.invoke(done.toFloat() / totalTiles)
                }
            }

            val outPixels = IntArray(finalW * finalH)
            for (i in outPixels.indices) {
                val w = weights[i]
                if (w > 1e-6f) {
                    val ai = i * 3
                    val r = (accum[ai] / w * 255f + 0.5f).toInt().coerceIn(0, 255)
                    val g = (accum[ai + 1] / w * 255f + 0.5f).toInt().coerceIn(0, 255)
                    val b = (accum[ai + 2] / w * 255f + 0.5f).toInt().coerceIn(0, 255)
                    outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    outPixels[i] = (0xFF shl 24)
                }
            }
            val outBitmap = Bitmap.createBitmap(finalW, finalH, Bitmap.Config.ARGB_8888)
            outBitmap.setPixels(outPixels, 0, finalW, 0, 0, finalW, finalH)
            val detectedScale = (scaleX + scaleY) / 2f
            val note = buildString {
                append("Локальная модель ${runner.engineName}: тайлов $totalTiles, масштаб ×")
                append(String.format(java.util.Locale.US, "%.2f", detectedScale))
                if (mode != AiEnhanceMode.UPSCALE) {
                    append(". Режим «${mode.label}» для локальной модели означает восстановление через image-to-image модель; результат зависит от её обучения.")
                }
                if (factor < 0.999f || projected2 > MAX_OUTPUT_EDGE) {
                    append(" Выход ограничен ${MAX_OUTPUT_EDGE} px по длинной стороне.")
                }
            }
            return LocalEnhanceResult(
                bitmap = outBitmap,
                engine = runner.engineName,
                modelName = file.name,
                tiles = totalTiles,
                modelScale = detectedScale,
                outputWidth = finalW,
                outputHeight = finalH,
                note = note
            )
        } finally {
            runCatching { runner.close() }
            runCatching { tempWork?.recycle() }
        }
    }

    private fun tileStarts(total: Int, tile: Int, stride: Int): List<Int> {
        if (total <= tile) return listOf(0)
        val starts = ArrayList<Int>()
        var s = 0
        val last = total - tile
        while (s < last) {
            starts.add(s)
            val next = s + stride
            if (next <= s) break
            s = next
        }
        if (starts.isEmpty() || starts.last() != last) starts.add(last)
        return starts
    }

    // ------------------------------------------------------------------
    // Model runners
    // ------------------------------------------------------------------

    private fun createRunner(file: File, engine: LocalEngine): ModelRunner {
        val ext = file.extension.lowercase()
        val chosen = when (engine) {
            LocalEngine.AUTO -> when (ext) {
                "tflite" -> LocalEngine.TFLITE
                "onnx" -> LocalEngine.ONNX
                else -> throw IllegalStateException("Неизвестный формат модели «.$ext». Выберите .tflite или .onnx")
            }
            LocalEngine.TFLITE -> if (ext != "tflite") throw IllegalStateException("Для движка TFLite нужен файл .tflite") else LocalEngine.TFLITE
            LocalEngine.ONNX -> if (ext != "onnx") throw IllegalStateException("Для движка ONNX нужен файл .onnx") else LocalEngine.ONNX
        }
        return when (chosen) {
            LocalEngine.TFLITE -> TfliteRunner(file)
            LocalEngine.ONNX -> OnnxRunner(file)
            LocalEngine.AUTO -> throw IllegalStateException("Не удалось определить движок модели")
        }
    }

    private enum class Layout { NHWC, NCHW }

    private fun layoutOf(shape: IntArray, what: String): Layout {
        if (shape.size != 4) throw IllegalStateException("Модель: $what должен быть 4D [N,H,W,C] или [N,C,H,W], получено ${shape.contentToString()}")
        val cLast = shape[3]
        val cFirst = shape[1]
        return when {
            cLast == 3 -> Layout.NHWC
            cFirst == 3 -> Layout.NCHW
            cLast == 1 || cFirst == 1 -> throw IllegalStateException("Модель: $what должен иметь 3 канала RGB, а не 1 (${shape.contentToString()})")
            cLast <= 0 && cFirst > 0 -> Layout.NCHW
            cFirst <= 0 && cLast > 0 -> Layout.NHWC
            else -> throw IllegalStateException("Модель: не удалось определить раскладку $what ${shape.contentToString()}. Нужен RGB-тензор NCHW или NHWC.")
        }
    }

    private abstract class ModelRunner : Closeable {
        abstract val engineName: String
        abstract val inputShape: IntArray
        abstract val outputShapeDeclared: IntArray
        val inputLayout: Layout by lazy { layoutOf(inputShape, "вход") }
        val outputLayout: Layout by lazy { layoutOf(outputShapeDeclared, "выход") }

        protected fun dimH(shape: IntArray, layout: Layout): Int = if (layout == Layout.NHWC) shape[1] else shape[2]
        protected fun dimW(shape: IntArray, layout: Layout): Int = if (layout == Layout.NHWC) shape[2] else shape[3]

        val fixedInH: Int get() = dimH(inputShape, inputLayout).let { if (it > 0) it else 0 }
        val fixedInW: Int get() = dimW(inputShape, inputLayout).let { if (it > 0) it else 0 }
        val fixedOutH: Int get() = dimH(outputShapeDeclared, outputLayout).let { if (it > 0) it else 0 }
        val fixedOutW: Int get() = dimW(outputShapeDeclared, outputLayout).let { if (it > 0) it else 0 }
        val hasDynamicInput: Boolean get() = fixedInH == 0 || fixedInW == 0
        val hasDynamicOutput: Boolean get() = fixedOutH == 0 || fixedOutW == 0

        var lastOutW: Int = 0
        var lastOutH: Int = 0

        open fun probeOutputSize(inW: Int, inH: Int): Pair<Int, Int>? =
            if (!hasDynamicInput && !hasDynamicOutput) fixedOutW to fixedOutH else null

        /** [inputNhwc] has inW*inH*3 floats in 0..1. Returns logical NHWC output in 0..1. */
        abstract fun run(inputNhwc: FloatArray, inW: Int, inH: Int): FloatArray

        protected fun toLayout(nhwc: FloatArray, w: Int, h: Int, layout: Layout): FloatArray {
            if (layout == Layout.NHWC) return nhwc
            val out = FloatArray(w * h * 3)
            val plane = w * h
            for (i in 0 until plane) {
                out[i] = nhwc[i * 3]
                out[plane + i] = nhwc[i * 3 + 1]
                out[2 * plane + i] = nhwc[i * 3 + 2]
            }
            return out
        }

        protected fun toLogicalNhwc(layoutValues: FloatArray, outShape: IntArray, layout: Layout): FloatArray {
            val oh = dimH(outShape, layout)
            val ow = dimW(outShape, layout)
            if (oh <= 0 || ow <= 0) throw IllegalStateException("Модель вернула пустой выход ${outShape.contentToString()}")
            val plane = ow * oh
            if (layoutValues.size < plane * 3) throw IllegalStateException("Модель вернула ${layoutValues.size} значений, нужно ${plane * 3}")
            val nhwc = FloatArray(plane * 3)
            if (layout == Layout.NHWC) {
                for (i in 0 until plane * 3) nhwc[i] = layoutValues[i]
            } else {
                for (i in 0 until plane) {
                    nhwc[i * 3] = layoutValues[i]
                    nhwc[i * 3 + 1] = layoutValues[plane + i]
                    nhwc[i * 3 + 2] = layoutValues[2 * plane + i]
                }
            }
            lastOutW = ow
            lastOutH = oh
            normalizeOutput(nhwc)
            return nhwc
        }

        private fun normalizeOutput(values: FloatArray) {
            var minV = Float.MAX_VALUE
            var maxV = -Float.MAX_VALUE
            for (v in values) {
                if (v.isNaN() || v.isInfinite()) continue
                if (v < minV) minV = v
                if (v > maxV) maxV = v
            }
            if (minV == Float.MAX_VALUE) {
                values.fill(0f)
                return
            }
            if (maxV > 1.8f && minV >= -0.25f) {
                for (i in values.indices) values[i] = (values[i] / 255f).coerceIn(0f, 1f)
            } else if (minV < -0.2f) {
                for (i in values.indices) values[i] = ((values[i] + 1f) * 0.5f).coerceIn(0f, 1f)
            } else {
                for (i in values.indices) values[i] = values[i].coerceIn(0f, 1f)
            }
        }
    }

    private class TfliteRunner(file: File) : ModelRunner() {
        override val engineName: String = "TFLite"
        private val interpreter: Interpreter
        private var currentShape: IntArray
        private val inputType: DataType
        override val inputShape: IntArray
        override val outputShapeDeclared: IntArray

        init {
            val options = Interpreter.Options().setNumThreads(4)
            interpreter = Interpreter(file, options)
            val inTensor = interpreter.getInputTensor(0)
            inputShape = inTensor.shape()
            inputType = inTensor.dataType()
            if (inputType != DataType.FLOAT32 && inputType != DataType.UINT8) {
                throw IllegalStateException("TFLite модель: поддерживается только FLOAT32/UINT8 вход, получен $inputType")
            }
            val outTensor = interpreter.getOutputTensor(0)
            val outType = outTensor.dataType()
            if (outType != DataType.FLOAT32 && outType != DataType.UINT8) {
                throw IllegalStateException("TFLite модель: поддерживается только FLOAT32/UINT8 выход, получен $outType")
            }
            outputShapeDeclared = outTensor.shape()
            currentShape = inputShape.copyOf()
            // Validate layout early.
            layoutOf(inputShape, "вход")
            layoutOf(outputShapeDeclared, "выход")
            if (!hasDynamicInput) {
                interpreter.allocateTensors()
            }
        }

        private fun shapeFor(inW: Int, inH: Int): IntArray =
            if (inputLayout == Layout.NHWC) intArrayOf(1, inH, inW, 3) else intArrayOf(1, 3, inH, inW)

        private fun ensureShape(inW: Int, inH: Int) {
            val needed = shapeFor(inW, inH)
            if (hasDynamicInput) {
                if (!needed.contentEquals(currentShape)) {
                    interpreter.resizeInput(0, needed)
                    interpreter.allocateTensors()
                    currentShape = needed
                }
            }
        }

        override fun probeOutputSize(inW: Int, inH: Int): Pair<Int, Int>? {
            ensureShape(inW, inH)
            val outShape = interpreter.getOutputTensor(0).shape()
            val oh = dimH(outShape, outputLayout)
            val ow = dimW(outShape, outputLayout)
            return if (oh > 0 && ow > 0) ow to oh else null
        }

        override fun run(inputNhwc: FloatArray, inW: Int, inH: Int): FloatArray {
            ensureShape(inW, inH)
            val arranged = toLayout(inputNhwc, inW, inH, inputLayout)
            val inElems = inW * inH * 3
            val inBuf: ByteBuffer
            if (inputType == DataType.FLOAT32) {
                inBuf = ByteBuffer.allocateDirect(inElems * 4).order(ByteOrder.nativeOrder())
                val fb = inBuf.asFloatBuffer()
                fb.put(arranged)
                fb.rewind()
            } else {
                inBuf = ByteBuffer.allocateDirect(inElems).order(ByteOrder.nativeOrder())
                for (v in arranged) inBuf.put((v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
                inBuf.rewind()
            }
            val outTensor = interpreter.getOutputTensor(0)
            val outShape = outTensor.shape()
            val outBuf = ByteBuffer.allocateDirect(outTensor.numBytes()).order(ByteOrder.nativeOrder())
            interpreter.run(inBuf, outBuf)
            outBuf.rewind()
            val raw = FloatArray(outTensor.numElements())
            if (outTensor.dataType() == DataType.FLOAT32) {
                outBuf.asFloatBuffer().get(raw)
            } else {
                val bytes = ByteArray(outTensor.numElements())
                outBuf.get(bytes)
                for (i in raw.indices) raw[i] = (bytes[i].toInt() and 0xFF) / 255f
            }
            val logical = toLogicalNhwc(raw, outShape, outputLayout)
            // uint8 outputs are already in 0..1; normalization is a no-op for that range.
            return logical
        }

        override fun close() {
            runCatching { interpreter.close() }
        }
    }

    private class OnnxRunner(file: File) : ModelRunner() {
        override val engineName: String = "ONNX Runtime"
        private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
        private val options: OrtSession.SessionOptions
        private val session: OrtSession
        private val inputName: String
        override val inputShape: IntArray
        override val outputShapeDeclared: IntArray

        init {
            options = OrtSession.SessionOptions()
            runCatching { options.setIntraOpNumThreads(4) }
            runCatching { options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT) }
            session = env.createSession(file.absolutePath, options)
            inputName = session.inputNames.firstOrNull() ?: throw IllegalStateException("ONNX модель без входов")
            val inInfo = session.inputInfo[inputName]?.info as? TensorInfo
                ?: throw IllegalStateException("Не удалось прочитать вход ONNX модели")
            if (inInfo.type != OnnxJavaType.FLOAT) {
                throw IllegalStateException("ONNX модель: поддерживается только FLOAT32 вход, получен ${inInfo.type}")
            }
            inputShape = inInfo.shape.map { it.toInt() }.toIntArray()
            val outName = session.outputNames.firstOrNull() ?: throw IllegalStateException("ONNX модель без выходов")
            val outInfo = session.outputInfo[outName]?.info as? TensorInfo
                ?: throw IllegalStateException("Не удалось прочитать выход ONNX модели")
            if (outInfo.type != OnnxJavaType.FLOAT) {
                throw IllegalStateException("ONNX модель: поддерживается только FLOAT32 выход, получен ${outInfo.type}")
            }
            outputShapeDeclared = outInfo.shape.map { it.toInt() }.toIntArray()
            layoutOf(inputShape, "вход")
            layoutOf(outputShapeDeclared, "выход")
        }

        override fun run(inputNhwc: FloatArray, inW: Int, inH: Int): FloatArray {
            val arranged = toLayout(inputNhwc, inW, inH, inputLayout)
            val shape = if (inputLayout == Layout.NHWC) {
                longArrayOf(1L, inH.toLong(), inW.toLong(), 3L)
            } else {
                longArrayOf(1L, 3L, inH.toLong(), inW.toLong())
            }
            val inputTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(arranged), shape)
            var result: OrtSession.Result? = null
            try {
                result = session.run(Collections.singletonMap(inputName, inputTensor))
                val outTensor = result.get(0) as? OnnxTensor
                    ?: throw IllegalStateException("ONNX модель вернула не тензор")
                val outInfo = outTensor.info as? TensorInfo
                    ?: throw IllegalStateException("Не удалось прочитать размер выхода ONNX модели")
                val outShape = outInfo.shape.map { it.toInt() }.toIntArray()
                val outElems = dimH(outShape, outputLayout) * dimW(outShape, outputLayout) * 3
                val raw = FloatArray(outElems)
                val fb = outTensor.floatBuffer
                fb.rewind()
                fb.get(raw)
                return toLogicalNhwc(raw, outShape, outputLayout)
            } finally {
                runCatching { result?.close() }
                runCatching { inputTensor.close() }
            }
        }

        override fun close() {
            runCatching { session.close() }
            runCatching { options.close() }
        }
    }
}
