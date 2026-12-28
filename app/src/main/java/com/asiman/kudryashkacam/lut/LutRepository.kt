package com.asiman.kudryashkacam.lut

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class LutRepository(private val context: Context) {

    private data class BuiltIn(val id: String, val asset: String, val name: String)

    private val builtIns = listOf(
        BuiltIn("builtin_cinema", "luts/cinema.cube", "Кино"),
        BuiltIn("builtin_clean_contrast", "luts/clean_contrast.cube", "Чистый контраст"),
        BuiltIn("builtin_night", "luts/night.cube", "Ночь"),
        BuiltIn("builtin_portrait", "luts/portrait.cube", "Портрет"),
        BuiltIn("builtin_film", "luts/film.cube", "Плёнка")
    )

    private val prefs = context.getSharedPreferences("kudryashka_luts", Context.MODE_PRIVATE)
    private val builtinDir = File(context.filesDir, "luts/builtin").apply { mkdirs() }
    private val userDir = File(context.filesDir, "luts/user").apply { mkdirs() }

    @Synchronized
    fun loadAll(): List<LutInfo> {
        val favorites = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toSet()
        val renames = readRenames()
        val result = ArrayList<LutInfo>()

        for (b in builtIns) {
            val file = File(builtinDir, "${b.id}.cube")
            if (!file.isFile) copyAsset(b)
            var parsed = runCatching { CubeLutParser.parse(file) }.getOrNull()
            if (parsed == null) {
                copyAsset(b, overwrite = true)
                parsed = runCatching { CubeLutParser.parse(file) }.getOrNull()
            }
            val name = renames[b.id]?.takeIf { it.isNotBlank() } ?: b.name
            if (parsed == null) {
                result.add(
                    LutInfo(
                        id = b.id, name = name, title = b.name, size = 0, source = LutSource.BUILTIN,
                        filePath = file.absolutePath, builtIn = true, favorite = b.id in favorites,
                        valid = false, error = "Встроенный LUT не читается"
                    )
                )
            } else {
                result.add(
                    LutInfo(
                        id = b.id, name = name, title = parsed.title.ifBlank { b.name }, size = parsed.size,
                        source = LutSource.BUILTIN, filePath = file.absolutePath, builtIn = true,
                        favorite = b.id in favorites, valid = true,
                        memoryBytes = parsed.data.size.toLong() * 4L
                    )
                )
            }
        }

        val users = readUserEntries().map { obj ->
            val id = obj.optString("id")
            val path = obj.optString("path")
            val file = File(path)
            val wasValid = obj.optBoolean("valid", true)
            val exists = file.isFile
            var name = renames[id]?.takeIf { it.isNotBlank() } ?: obj.optString("name", "LUT")
            val sourceName = obj.optString("source", LutSource.CUBE.name)
            val source = runCatching { LutSource.valueOf(sourceName) }.getOrDefault(LutSource.CUBE)
            val parsedOnLoad = if (wasValid && exists && obj.optBoolean("recheck", false)) {
                runCatching { if (source == LutSource.HALD_PNG) HaldClutParser.parse(file) else CubeLutParser.parse(file) }.getOrNull()
            } else null
            val valid = if (parsedOnLoad != null) true else wasValid && exists
            val error = when {
                !exists -> "Файл удалён или перемещён"
                !valid -> obj.optString("error", "Файл LUT повреждён")
                else -> null
            }
            if (source == LutSource.BUILTIN) name = obj.optString("name", name)
            LutInfo(
                id = id,
                name = name,
                title = parsedOnLoad?.title ?: obj.optString("title", name),
                size = parsedOnLoad?.size ?: obj.optInt("size", 0),
                source = source,
                filePath = path,
                builtIn = false,
                favorite = id in favorites,
                valid = valid,
                error = error,
                memoryBytes = parsedOnLoad?.data?.size?.toLong()?.times(4L) ?: obj.optLong("memoryBytes", 0L),
                importedAt = obj.optLong("importedAt", 0L)
            )
        }.sortedByDescending { it.importedAt }

        result.addAll(users)
        return result
    }

    @Synchronized
    @Throws(LutParseException::class)
    fun importFromUri(uri: Uri): LutInfo {
        val displayName = queryDisplayName(uri) ?: "lut_${System.currentTimeMillis()}"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val source = when (ext) {
            "cube" -> LutSource.CUBE
            "png" -> LutSource.HALD_PNG
            else -> throw LutParseException("Поддерживаются только 3D .cube и PNG Hald CLUT. Выбран файл «$displayName»")
        }
        val id = "user_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val tmp = File(userDir, "$id.tmp")
        val finalFile = File(userDir, "$id.$ext")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw LutParseException("Не удалось открыть выбранный файл")
            input.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > 96L * 1024L * 1024L) throw LutParseException("Файл LUT больше 96 МБ")
                        out.write(buf, 0, n)
                    }
                }
            }
            if (!tmp.isFile || tmp.length() == 0L) throw LutParseException("Выбранный файл пуст")
            val parsed = try {
                if (source == LutSource.HALD_PNG) HaldClutParser.parse(tmp) else CubeLutParser.parse(tmp)
            } catch (e: LutParseException) {
                throw e
            } catch (e: Exception) {
                throw LutParseException("Не удалось разобрать LUT: ${e.message ?: "неизвестная ошибка"}")
            }
            if (!tmp.renameTo(finalFile)) {
                tmp.copyTo(finalFile, overwrite = true)
                tmp.delete()
            }
            val baseName = displayName.substringBeforeLast('.').trim().take(32).ifBlank { "LUT" }
            val info = LutInfo(
                id = id,
                name = baseName,
                title = parsed.title.ifBlank { baseName },
                size = parsed.size,
                source = source,
                filePath = finalFile.absolutePath,
                builtIn = false,
                favorite = false,
                valid = true,
                memoryBytes = parsed.data.size.toLong() * 4L,
                importedAt = System.currentTimeMillis()
            )
            val entries = readUserEntries().toMutableList()
            entries.add(0, userEntryJson(info, parsed.data.size.toLong() * 4L, true, null))
            writeUserEntries(entries)
            return info
        } catch (e: Exception) {
            tmp.delete()
            finalFile.delete()
            if (e is LutParseException) throw e
            throw LutParseException("Импорт LUT не удался: ${e.message ?: "ошибка чтения"}")
        }
    }

    @Synchronized
    fun rename(id: String, newName: String): LutInfo {
        val clean = newName.trim().replace(Regex("\\s+"), " ").take(32)
        if (clean.isEmpty()) throw LutParseException("Имя LUT не может быть пустым")
        val map = readRenames().toMutableMap()
        map[id] = clean
        prefs.edit().putString(KEY_RENAMES, JSONObject(map as Map<*, *>).toString()).apply()

        val entries = readUserEntries()
        val idx = entries.indexOfFirst { it.optString("id") == id }
        if (idx >= 0) {
            entries[idx].put("name", clean)
            writeUserEntries(entries)
        }
        return loadAll().firstOrNull { it.id == id } ?: throw LutParseException("LUT не найден")
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val info = loadAll().firstOrNull { it.id == id } ?: return false
        if (info.builtIn) throw LutParseException("Встроенный LUT нельзя удалить — его можно заменить или отключить")
        val entries = readUserEntries().toMutableList()
        entries.removeAll { it.optString("id") == id }
        writeUserEntries(entries)
        info.filePath?.let { File(it).delete() }
        val favorites = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toMutableSet()
        favorites.remove(id)
        prefs.edit().putStringSet(KEY_FAVORITES, favorites).apply()
        val renames = readRenames().toMutableMap()
        if (renames.remove(id) != null) {
            prefs.edit().putString(KEY_RENAMES, JSONObject(renames as Map<*, *>).toString()).apply()
        }
        return true
    }

    @Synchronized
    fun toggleFavorite(id: String): LutInfo {
        val favorites = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toMutableSet()
        if (!favorites.add(id)) favorites.remove(id)
        prefs.edit().putStringSet(KEY_FAVORITES, favorites).apply()
        return loadAll().firstOrNull { it.id == id } ?: throw LutParseException("LUT не найден")
    }

    @Synchronized
    @Throws(LutParseException::class)
    fun loadData(id: String): Lut3DData {
        val info = loadAll().firstOrNull { it.id == id } ?: throw LutParseException("LUT не найден")
        if (!info.valid) throw LutParseException(info.error ?: "LUT повреждён")
        return info.to3D() ?: throw LutParseException("Не удалось загрузить данные LUT")
    }

    @Synchronized
    fun markAllForRecheck() {
        val entries = readUserEntries()
        entries.forEach { it.put("recheck", true) }
        writeUserEntries(entries)
        // After a successful recheck we do not need to decode PNG files on every launch.
        // The valid flag is refreshed during the next loadAll(), then recheck is cleared below.
        var refreshed = false
        val checked = readUserEntries().map { obj ->
            val file = File(obj.optString("path"))
            val sourceName = obj.optString("source", LutSource.CUBE.name)
            val source = runCatching { LutSource.valueOf(sourceName) }.getOrDefault(LutSource.CUBE)
            if (obj.optBoolean("recheck", false) && file.isFile) {
                val parsed = runCatching {
                    if (source == LutSource.HALD_PNG) HaldClutParser.parse(file) else CubeLutParser.parse(file)
                }.getOrNull()
                if (parsed != null) {
                    obj.put("valid", true)
                    obj.put("size", parsed.size)
                    obj.put("title", parsed.title)
                    obj.put("memoryBytes", parsed.data.size.toLong() * 4L)
                    obj.put("error", "")
                } else {
                    obj.put("valid", false)
                    obj.put("error", "Файл LUT повреждён или не является корректным 3D LUT")
                }
                obj.put("recheck", false)
                refreshed = true
            }
            obj
        }
        if (refreshed) writeUserEntries(checked)
    }

    private fun copyAsset(b: BuiltIn, overwrite: Boolean = false) {
        runCatching {
            val target = File(builtinDir, "${b.id}.cube")
            if (overwrite || !target.isFile) {
                context.assets.open(b.asset).use { ins ->
                    target.outputStream().use { out -> ins.copyTo(out) }
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun userEntryJson(info: LutInfo, memoryBytes: Long, valid: Boolean, error: String?): JSONObject =
        JSONObject().apply {
            put("id", info.id)
            put("name", info.name)
            put("title", info.title)
            put("size", info.size)
            put("source", info.source.name)
            put("path", info.filePath ?: "")
            put("importedAt", info.importedAt)
            put("valid", valid)
            put("memoryBytes", memoryBytes)
            put("error", error ?: "")
            put("recheck", false)
        }

    private fun readUserEntries(): MutableList<JSONObject> {
        val raw = prefs.getString(KEY_USER_LUTS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i -> arr.getJSONObject(i) }
        }.getOrDefault(mutableListOf())
    }

    private fun writeUserEntries(entries: List<JSONObject>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it) }
        prefs.edit().putString(KEY_USER_LUTS, arr.toString()).apply()
    }

    private fun readRenames(): Map<String, String> {
        val raw = prefs.getString(KEY_RENAMES, "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                for (k in obj.keys()) put(k, obj.optString(k))
            }
        }.getOrDefault(emptyMap())
    }

    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_RENAMES = "renames"
        private const val KEY_USER_LUTS = "user_luts"
        const val BUILTIN_NIGHT = "builtin_night"
        const val BUILTIN_PORTRAIT = "builtin_portrait"
        const val BUILTIN_FILM = "builtin_film"
    }
}
