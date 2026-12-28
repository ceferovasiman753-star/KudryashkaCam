package com.asiman.kudryashkacam.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.asiman.kudryashkacam.data.GalleryItem
import com.asiman.kudryashkacam.data.GalleryType
import com.asiman.kudryashkacam.lut.LutParseException
import java.io.File

data class SavedMedia(
    val uri: Uri,
    val displayName: String,
    val relativePath: String,
    val mimeType: String
)

/**
 * All user-visible media goes through MediaStore:
 *  - photos: Pictures/KudryashkaCam
 *  - RAW DNG: Pictures/KudryashkaCam/RAW
 *  - videos: Movies/KudryashkaCam
 *  - Live Photo motion/meta companions: hidden Pictures/KudryashkaCam/.live
 */
class MediaRepository(private val context: Context) {

    private val resolver = context.contentResolver

    fun saveImageBytes(
        bytes: ByteArray,
        baseName: String,
        extension: String,
        mimeType: String,
        relativePath: String = PICTURES_DIR,
        subFolder: String? = null
    ): SavedMedia {
        val baseDir = relativePath.trim().trimEnd('/')
        val dir = if (subFolder.isNullOrBlank()) "$baseDir/" else "$baseDir/$subFolder/"
        val name = "$baseName.$extension"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = if (mimeType.startsWith("video/")) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("MediaStore отказал в создании файла $name")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IllegalStateException("Не удалось открыть поток записи")
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return SavedMedia(uri, name, dir, mimeType)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    fun saveVideoFile(source: File, baseName: String, displayName: String = "$baseName.mp4"): SavedMedia {
        val dir = "$MOVIES_DIR/"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("MediaStore отказал в создании видео")
        try {
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("Не удалось открыть поток записи видео")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return SavedMedia(uri, displayName, dir, "video/mp4")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    fun saveHiddenMotion(source: File, imageBaseName: String): Uri {
        val dir = "$PICTURES_DIR/.live/"
        val name = ".${imageBaseName}_motion.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("MediaStore отказал в создании motion-фрагмента")
        try {
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("Не удалось записать motion-фрагмент")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    fun saveHiddenMetadata(bytes: ByteArray, imageBaseName: String): Uri {
        val fileName = ".${imageBaseName}_meta.json"
        val dir = "$PICTURES_DIR/.live/"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching {
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val inserted = resolver.insert(collection, values) ?: return@runCatching null
            resolver.openOutputStream(inserted)?.use { it.write(bytes) } ?: return@runCatching null
            resolver.update(inserted, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            inserted
        }.getOrNull()
        if (uri != null) return uri

        // Fallback for devices whose Files collection rejects JSON in Pictures.
        val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "KudryashkaCam/live")
        fallbackDir.mkdirs()
        val file = File(fallbackDir, fileName)
        file.writeBytes(bytes)
        return Uri.fromFile(file)
    }

    fun loadGallery(liveStore: LivePhotoStore): List<GalleryItem> {
        val items = ArrayList<GalleryItem>()
        runCatching {
            resolver.query(
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATE_TAKEN,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.SIZE
                ),
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} NOT LIKE '.%'",
                arrayOf("$PICTURES_DIR%"),
                "${MediaStore.MediaColumns.DATE_TAKEN} DESC, ${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val pathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val name = c.getString(nameCol) ?: continue
                    val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000L)
                    val companion = liveStore.get(name)
                    items.add(
                        GalleryItem(
                            id = id,
                            uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                            type = GalleryType.IMAGE,
                            displayName = name,
                            dateTaken = taken,
                            width = c.getInt(wCol),
                            height = c.getInt(hCol),
                            durationMs = 0L,
                            mimeType = c.getString(mimeCol) ?: "image/jpeg",
                            relativePath = c.getString(pathCol) ?: "$PICTURES_DIR/",
                            sizeBytes = c.getLong(sizeCol),
                            motionUri = companion?.motionUri,
                            motionDurationMs = companion?.durationMs ?: 0L
                        )
                    )
                }
            }
        }
        runCatching {
            resolver.query(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATE_TAKEN,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.Video.Media.DURATION
                ),
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} NOT LIKE '.%'",
                arrayOf("$MOVIES_DIR%"),
                "${MediaStore.MediaColumns.DATE_TAKEN} DESC, ${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val pathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val name = c.getString(nameCol) ?: continue
                    val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000L)
                    items.add(
                        GalleryItem(
                            id = id,
                            uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                            type = GalleryType.VIDEO,
                            displayName = name,
                            dateTaken = taken,
                            width = c.getInt(wCol),
                            height = c.getInt(hCol),
                            durationMs = c.getLong(durCol),
                            mimeType = c.getString(mimeCol) ?: "video/mp4",
                            relativePath = c.getString(pathCol) ?: "$MOVIES_DIR/",
                            sizeBytes = c.getLong(sizeCol)
                        )
                    )
                }
            }
        }
        return items.sortedByDescending { it.dateTaken }
    }

    fun deleteItem(item: GalleryItem, liveStore: LivePhotoStore): Boolean {
        var deleted = false
        if (item.type == GalleryType.IMAGE) {
            val companion = liveStore.get(item.displayName)
            runCatching { resolver.delete(item.uri, null, null) }.also { deleted = it.isSuccess }
            if (companion != null) {
                runCatching { resolver.delete(companion.motionUri, null, null) }
                companion.metaUri?.let { meta ->
                    runCatching {
                        if (meta.scheme == "file") File(meta.path ?: "").delete()
                        else resolver.delete(meta, null, null)
                    }
                }
                liveStore.remove(item.displayName)
            }
            // Remove derived AI copies that share the base name and live next to the original.
            runCatching {
                val base = item.displayName.substringBeforeLast('.')
                val aiSelection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
                resolver.delete(
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    aiSelection,
                    arrayOf(item.relativePath, "${base}_AI%.jpg")
                )
            }
        } else {
            runCatching { resolver.delete(item.uri, null, null) }.also { deleted = it.isSuccess }
        }
        return deleted
    }

    fun relativePathOf(uri: Uri, type: GalleryType): String? {
        val collection = if (type == GalleryType.VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return runCatching {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: when (type) {
            GalleryType.IMAGE -> "$PICTURES_DIR/"
            GalleryType.VIDEO -> "$MOVIES_DIR/"
        }
    }

    fun deleteUriQuietly(uri: Uri?) {
        if (uri == null) return
        runCatching { resolver.delete(uri, null, null) }
    }

    companion object {
        const val PICTURES_DIR = "Pictures/KudryashkaCam"
        const val MOVIES_DIR = "Movies/KudryashkaCam"
    }
}
