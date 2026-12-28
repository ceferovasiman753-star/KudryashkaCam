package com.asiman.kudryashkacam.media

import android.content.Context
import android.net.Uri
import com.asiman.kudryashkacam.data.LiveCompanion
import org.json.JSONObject

/** Persistent pairing between a visible Live Photo JPEG and its hidden motion fragment. */
class LivePhotoStore(context: Context) {
    private val prefs = context.getSharedPreferences("kudryashka_live", Context.MODE_PRIVATE)

    @Synchronized
    fun put(companion: LiveCompanion) {
        val map = loadMap()
        map[companion.imageName] = companion
        saveMap(map)
    }

    @Synchronized
    fun get(imageName: String): LiveCompanion? = loadMap()[imageName]

    @Synchronized
    fun remove(imageName: String) {
        val map = loadMap()
        if (map.remove(imageName) != null) saveMap(map)
    }

    @Synchronized
    fun all(): Map<String, LiveCompanion> = loadMap()

    private fun loadMap(): MutableMap<String, LiveCompanion> {
        val raw = prefs.getString(KEY_MAP, "{}") ?: "{}"
        val result = LinkedHashMap<String, LiveCompanion>()
        runCatching {
            val root = JSONObject(raw)
            for (name in root.keys()) {
                val o = root.optJSONObject(name) ?: continue
                val motion = o.optString("motionUri")
                if (motion.isBlank()) continue
                result[name] = LiveCompanion(
                    imageName = name,
                    motionUri = Uri.parse(motion),
                    metaUri = o.optString("metaUri").takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                    durationMs = o.optLong("durationMs"),
                    captureAt = o.optLong("captureAt"),
                    width = o.optInt("width"),
                    height = o.optInt("height")
                )
            }
        }
        return result
    }

    private fun saveMap(map: Map<String, LiveCompanion>) {
        val root = JSONObject()
        for ((name, c) in map) {
            root.put(
                name,
                JSONObject().apply {
                    put("motionUri", c.motionUri.toString())
                    put("metaUri", c.metaUri?.toString() ?: "")
                    put("durationMs", c.durationMs)
                    put("captureAt", c.captureAt)
                    put("width", c.width)
                    put("height", c.height)
                }
            )
        }
        prefs.edit().putString(KEY_MAP, root.toString()).apply()
    }

    companion object {
        private const val KEY_MAP = "live_map"
    }
}
