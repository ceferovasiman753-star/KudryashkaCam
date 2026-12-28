package com.asiman.kudryashkacam.enhance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.asiman.kudryashkacam.data.AiEnhanceMode
import com.asiman.kudryashkacam.data.AiProvider
import com.asiman.kudryashkacam.data.AiSettings
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

data class RemoteEnhanceResult(
    val bitmap: Bitmap,
    val provider: AiProvider,
    val model: String,
    val note: String
)

class AiEnhanceException(message: String) : Exception(message)

data class ImportedLocalModel(val file: File, val displayName: String, val sizeBytes: Long)

/**
 * Post-capture AI enhancement.
 *
 * Remote providers are real REST calls; the user supplies their own key, endpoint and model.
 * No key is bundled and no request is sent without an explicit "Улучшить" action.
 */
class AiEnhanceManager(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(320, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val jpegMedia = "image/jpeg".toMediaType()

    suspend fun enhanceRemote(source: Bitmap, ai: AiSettings, mode: AiEnhanceMode): RemoteEnhanceResult = withContext(Dispatchers.IO) {
        val prepared = prepareForRemote(source)
        val out = ByteArrayOutputStream()
        if (!prepared.compress(Bitmap.CompressFormat.JPEG, 95, out)) throw AiEnhanceException("Не удалось подготовить JPEG для API")
        val jpeg = out.toByteArray()
        val bytes: ByteArray = when (ai.provider) {
            AiProvider.OPENAI_COMPATIBLE -> requestOpenAiCompatible(ai, mode, jpeg, flexible = false)
            AiProvider.CUSTOM_REST -> requestOpenAiCompatible(ai, mode, jpeg, flexible = true)
            AiProvider.STABILITY -> requestStability(ai, mode, jpeg)
            AiProvider.REPLICATE -> requestReplicate(ai, mode, jpeg)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw AiEnhanceException("Провайдер вернул данные, но они не декодируются как изображение")
        if (prepared !== source) prepared.recycle()
        RemoteEnhanceResult(
            bitmap = decoded,
            provider = ai.provider,
            model = ai.model.ifBlank { ai.provider.defaultModel },
            note = "API ${ai.provider.label} · ${ai.model.ifBlank { ai.provider.defaultModel }} · вход ${source.width}×${source.height} → результат ${decoded.width}×${decoded.height}"
        )
    }

    fun importLocalModel(uri: Uri): ImportedLocalModel {
        val name = queryDisplayName(uri) ?: "model_${System.currentTimeMillis()}"
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext != "tflite" && ext != "onnx") {
            throw AiEnhanceException("Поддерживаются только файлы моделей .tflite и .onnx")
        }
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val safe = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).ifBlank { "model" }
        val target = File(dir, "${safe}_${System.currentTimeMillis().toString().takeLast(6)}.$ext")
        val input = context.contentResolver.openInputStream(uri) ?: throw AiEnhanceException("Не удалось открыть файл модели")
        input.use { ins ->
            target.outputStream().use { outs ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n <= 0) break
                    outs.write(buf, 0, n)
                }
            }
        }
        if (!target.isFile || target.length() < 1024L) {
            target.delete()
            throw AiEnhanceException("Файл модели пуст или слишком мал")
        }
        return ImportedLocalModel(target, name, target.length())
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun prepareForRemote(source: Bitmap): Bitmap {
        val maxEdge = 2048
        if (max(source.width, source.height) <= maxEdge) return source
        return BitmapUtils.fitInside(source, maxEdge).let { if (it === source) source.copy(Bitmap.Config.ARGB_8888, false) else it }
    }

    // ------------------------------------------------------------------
    // Provider implementations
    // ------------------------------------------------------------------

    private fun requestOpenAiCompatible(ai: AiSettings, mode: AiEnhanceMode, jpeg: ByteArray, flexible: Boolean): ByteArray {
        if (ai.apiKey().isBlank()) throw AiEnhanceException("Укажите API-ключ для ${ai.provider.label}")
        var base = ai.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw AiEnhanceException("Укажите Base URL / endpoint")
        if (!base.startsWith("https://")) throw AiEnhanceException("Разрешены только HTTPS-адреса API")
        val endpoint = if (flexible) {
            base
        } else if (base.endsWith("/images/edits")) {
            base
        } else if (base.endsWith("/images")) {
            "$base/edits"
        } else {
            "$base/images/edits"
        }
        val model = ai.model.trim().ifBlank { ai.provider.defaultModel }
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("prompt", mode.prompt)
            .addFormDataPart("n", "1")
            .addFormDataPart("image", "input.jpg", jpeg.toRequestBody(jpegMedia))
            .apply {
                if (flexible) addFormDataPart("mode", mode.name.lowercase())
            }
            .build()
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${ai.apiKey().trim()}")
            .header("Accept", "application/json, image/*")
            .post(multipart)
            .build()
        client.newCall(request).execute().use { response ->
            val contentType = response.header("Content-Type") ?: ""
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw AiEnhanceException(httpError(response.code, bytes))
            }
            if (contentType.startsWith("image/")) return bytes
            return extractFlexibleImage(bytes, ai.apiKey())
        }
    }

    private fun requestStability(ai: AiSettings, mode: AiEnhanceMode, jpeg: ByteArray): ByteArray {
        if (ai.apiKey().isBlank()) throw AiEnhanceException("Укажите API-ключ Stability AI")
        val rawBase = ai.baseUrl.trim().trimEnd('/').ifBlank { AiProvider.STABILITY.defaultBaseUrl }
        if (!rawBase.startsWith("https://")) throw AiEnhanceException("Разрешены только HTTPS-адреса API")
        val root = when {
            rawBase.endsWith("/v2beta") -> rawBase
            rawBase.contains("/v2beta/") -> rawBase.substringBefore("/v2beta") + "/v2beta"
            else -> "$rawBase/v2beta"
        }
        val modelLower = ai.model.lowercase()
        val endpoint: String
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("image", "input.jpg", jpeg.toRequestBody(jpegMedia))
            .addFormDataPart("output_format", "jpeg")
        if (mode == AiEnhanceMode.UPSCALE) {
            endpoint = when {
                modelLower.contains("conservative") -> "$root/stable-image/upscale/conservative"
                modelLower.contains("creative") -> "$root/stable-image/upscale/creative"
                else -> "$root/stable-image/upscale/fast"
            }
            if (endpoint.endsWith("/creative")) {
                builder.addFormDataPart("prompt", mode.prompt)
            }
        } else {
            endpoint = "$root/stable-image/generate/sd3"
            builder.addFormDataPart("mode", "image-to-image")
            builder.addFormDataPart("prompt", mode.prompt)
            builder.addFormDataPart("strength", "0.35")
            builder.addFormDataPart("model", ai.model.trim().ifBlank { AiProvider.STABILITY.defaultModel })
        }
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${ai.apiKey().trim()}")
            .header("Accept", "image/*")
            .post(builder.build())
            .build()
        client.newCall(request).execute().use { response ->
            val contentType = response.header("Content-Type") ?: ""
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) throw AiEnhanceException(httpError(response.code, bytes))
            if (contentType.startsWith("image/")) return bytes
            return extractFlexibleImage(bytes, ai.apiKey())
        }
    }

    private fun requestReplicate(ai: AiSettings, mode: AiEnhanceMode, jpeg: ByteArray): ByteArray {
        if (ai.apiKey().isBlank()) throw AiEnhanceException("Укажите API-ключ Replicate")
        val rawBase = ai.baseUrl.trim().trimEnd('/').ifBlank { AiProvider.REPLICATE.defaultBaseUrl }
        if (!rawBase.startsWith("https://")) throw AiEnhanceException("Разрешены только HTTPS-адреса API")
        val base = if (rawBase.endsWith("/v1")) rawBase else "$rawBase/v1"
        val model = ai.model.trim().ifBlank { AiProvider.REPLICATE.defaultModel }
        val input = JSONObject().apply {
            put("image", "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP))
            put("prompt", mode.prompt)
        }
        val body = JSONObject()
        val endpoint: String
        if (model.contains(":")) {
            endpoint = "$base/predictions"
            body.put("version", model.substringAfterLast(':'))
        } else {
            if (!model.contains("/")) throw AiEnhanceException("Модель Replicate должна быть owner/name или owner/name:version")
            endpoint = "$base/models/$model/predictions"
        }
        body.put("input", input)
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${ai.apiKey().trim()}")
            .header("Prefer", "wait=60")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        val first = executeJson(request)
        var prediction = first
        var pollUrl = first.optString("urls").let { urlsString ->
            if (urlsString.isBlank()) "" else runCatching { JSONObject(urlsString).optString("get") }.getOrDefault("")
        }
        if (prediction.optString("urls").startsWith("{")) {
            pollUrl = runCatching { JSONObject(prediction.optString("urls")).optString("get") }.getOrDefault(pollUrl)
        }
        var status = prediction.optString("status")
        var attempts = 0
        while (status != "succeeded" && status != "failed" && status != "canceled" && attempts < 100) {
            if (pollUrl.isBlank() && prediction.optString("id").isNotBlank()) {
                pollUrl = "$base/predictions/${prediction.optString("id")}"
            }
            if (pollUrl.isBlank()) throw AiEnhanceException("Replicate не вернул URL для опроса статуса")
            Thread.sleep(1800L)
            val getReq = Request.Builder()
                .url(pollUrl)
                .header("Authorization", "Bearer ${ai.apiKey().trim()}")
                .get()
                .build()
            prediction = executeJson(getReq)
            status = prediction.optString("status")
            attempts++
        }
        if (status != "succeeded") {
            val detail = prediction.optString("error").ifBlank { "статус $status" }
            throw AiEnhanceException("Replicate: $detail")
        }
        return extractReplicateOutput(prediction, ai.apiKey())
    }

    private fun executeJson(request: Request): JSONObject {
        client.newCall(request).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) throw AiEnhanceException(httpError(response.code, bytes))
            val text = bytes.toString(Charsets.UTF_8)
            return runCatching { JSONObject(text) }.getOrElse {
                throw AiEnhanceException("API вернул не JSON: ${text.take(240)}")
            }
        }
    }

    private fun extractReplicateOutput(prediction: JSONObject, apiKey: String): ByteArray {
        val output = prediction.opt("output") ?: throw AiEnhanceException("Replicate: пустой output")
        val candidates = ArrayList<String>()
        fun collect(v: Any?) {
            when (v) {
                is String -> candidates.add(v)
                is JSONArray -> for (i in 0 until v.length()) collect(v.opt(i))
                is JSONObject -> {
                    for (key in listOf("url", "image", "output")) {
                        if (v.has(key)) collect(v.opt(key))
                    }
                }
            }
        }
        collect(output)
        if (candidates.isEmpty()) throw AiEnhanceException("Replicate: output не содержит изображение")
        for (c in candidates) {
            val bytes = fetchImageReference(c, apiKey)
            if (bytes != null) return bytes
        }
        throw AiEnhanceException("Replicate: не удалось скачать результат")
    }

    private fun fetchImageReference(ref: String, apiKey: String): ByteArray? {
        val trimmed = ref.trim()
        if (trimmed.startsWith("data:image", ignoreCase = true)) {
            val comma = trimmed.indexOf(',')
            if (comma > 0) return runCatching { Base64.decode(trimmed.substring(comma + 1), Base64.DEFAULT) }.getOrNull()
            return null
        }
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val req = Request.Builder().url(trimmed).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                return if (bytes.isNotEmpty()) bytes else null
            }
        }
        // Raw base64 without data URI prefix.
        if (trimmed.length > 128) {
            return runCatching { Base64.decode(trimmed, Base64.DEFAULT) }.getOrNull()
        }
        return null
    }

    private fun extractFlexibleImage(bytes: ByteArray, apiKey: String): ByteArray {
        val text = bytes.toString(Charsets.UTF_8)
        val json = runCatching { JSONObject(text) }.getOrElse {
            throw AiEnhanceException("API вернул не изображение и не JSON: ${text.take(240)}")
        }
        parseErrorIfAny(json)
        val refs = ArrayList<String>()
        fun addIfString(v: Any?) {
            if (v is String && v.isNotBlank()) refs.add(v)
        }
        // Common OpenAI / custom fields.
        addIfString(json.optString("b64_json").takeIf { it.isNotBlank() })
        addIfString(json.optString("image").takeIf { it.isNotBlank() })
        addIfString(json.optString("image_base64").takeIf { it.isNotBlank() })
        addIfString(json.optString("url").takeIf { it.isNotBlank() })
        json.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                addIfString(item.optString("b64_json").takeIf { it.isNotBlank() })
                addIfString(item.optString("url").takeIf { it.isNotBlank() })
                addIfString(item.optString("image").takeIf { it.isNotBlank() })
            }
        }
        json.optJSONArray("images")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                if (item is String) addIfString(item)
                if (item is JSONObject) {
                    addIfString(item.optString("b64_json").takeIf { it.isNotBlank() })
                    addIfString(item.optString("url").takeIf { it.isNotBlank() })
                }
            }
        }
        json.opt("output")?.let { output ->
            if (output is String) addIfString(output)
            if (output is JSONArray) {
                for (i in 0 until output.length()) {
                    val item = output.opt(i)
                    if (item is String) addIfString(item)
                    if (item is JSONObject) {
                        addIfString(item.optString("url").takeIf { it.isNotBlank() })
                        addIfString(item.optString("b64_json").takeIf { it.isNotBlank() })
                    }
                }
            }
        }
        for (ref in refs) {
            val data = if (ref.startsWith("http")) fetchImageReference(ref, apiKey) else decodeBase64Loose(ref)
            if (data != null && data.isNotEmpty()) return data
        }
        throw AiEnhanceException("В ответе API нет изображения (b64_json / url / image). Проверьте формат ответа провайдера.")
    }

    private fun decodeBase64Loose(value: String): ByteArray? {
        val v = if (value.startsWith("data:", ignoreCase = true)) value.substringAfter(',') else value
        return runCatching { Base64.decode(v, Base64.DEFAULT) }.getOrNull()
    }

    private fun parseErrorIfAny(json: JSONObject) {
        val err = json.opt("error")
        val message = when (err) {
            is JSONObject -> err.optString("message").ifBlank { err.optString("code") }
            is String -> err
            else -> ""
        }.ifBlank { json.optString("message") }.ifBlank { json.optString("detail") }
        if (message.isNotBlank() && !json.has("data") && !json.has("output") && !json.has("b64_json") && !json.has("image")) {
            throw AiEnhanceException("API: $message")
        }
    }

    private fun httpError(code: Int, bytes: ByteArray): String {
        val text = bytes.toString(Charsets.UTF_8).take(600)
        val msg = runCatching {
            val json = JSONObject(text)
            val err = json.opt("error")
            when (err) {
                is JSONObject -> err.optString("message")
                is String -> err
                else -> json.optString("message").ifBlank { json.optString("detail") }
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: text
        return "HTTP $code: ${msg.take(320)}"
    }

    private fun max(a: Int, b: Int): Int = if (a > b) a else b
}
