package com.asiman.kudryashkacam.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import androidx.camera.core.CameraSelector
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class LiveClip(
    val files: List<File>,
    val captureAt: Long,
    val firstSegmentIndex: Int,
    val lastSegmentIndex: Int,
    val durationMs: Long
) {
    fun cleanup() {
        files.firstOrNull()?.parentFile?.let { dir -> runCatching { dir.deleteRecursively() } }
    }
}

/**
 * Rolling recorder for Live Photo.
 *
 * CameraX Recorder writes short MP4 segments (1.5 s each, 720p max, with sound when
 * RECORD_AUDIO is granted). The last segments stay in a ring. A shutter request keeps
 * the previous finalized segment, the segment active at shutter time, and the next
 * segment that finalizes after the shutter. Those files are copied and concatenated
 * by [LivePhotoExporter]. This gives real footage and audio around the exact shutter
 * moment without recording an unbounded video.
 */
class LivePhotoRingBuffer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val segmentDurationMs: Long = 1500L
) {
    private data class Segment(val index: Int, val file: File, val startedAt: Long)
    private data class PendingRequest(
        val id: Long,
        val minIndex: Int,
        val targetIndex: Int,
        val captureAt: Long,
        val deferred: CompletableDeferred<LiveClip?>
    )

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val segmentDir = File(context.cacheDir, "live_ring").apply { mkdirs() }

    private var running = false
    private var sessionId = 0
    private var segmentIndex = 0
    private var recording: Recording? = null
    private var activeSegment: Segment? = null
    private val finalized = ArrayDeque<Segment>()
    private val pending = ArrayList<PendingRequest>()
    private var requestCounter = 0L
    private var hasAudio = false

    val isRunning: Boolean get() = running

    fun start(videoCapture: VideoCapture<Recorder>) {
        if (running) return
        lastCapture = videoCapture
        sessionId++
        finalizePendingAsNull()
        runCatching { segmentDir.listFiles()?.forEach { it.deleteRecursively() } }
        segmentDir.mkdirs()
        finalized.clear()
        activeSegment = null
        recording = null
        segmentIndex = 0
        hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        running = true
        val session = sessionId
        startNextSegment(videoCapture, session)
    }

    fun stop() {
        if (!running && activeSegment == null) return
        running = false
        sessionId++
        finalizePendingAsNull()
        val rec = recording
        recording = null
        val seg = activeSegment
        activeSegment = null
        runCatching { rec?.stop() }
        seg?.let { scheduleFileRemoval(it.file) }
    }

    /**
     * Requests a clip centered on the shutter moment. Returns null if Live Photo recording
     * is not running or if the next segment does not finalize within the timeout.
     */
    fun requestClip(): CompletableDeferred<LiveClip?> {
        val deferred = CompletableDeferred<LiveClip?>()
        if (!running) {
            deferred.complete(null)
            return deferred
        }
        val current = activeSegment
        val baseIndex = current?.index ?: (segmentIndex + 1)
        val req = PendingRequest(
            id = ++requestCounter,
            minIndex = (baseIndex - 1).coerceAtLeast(1),
            targetIndex = baseIndex + 1,
            captureAt = System.currentTimeMillis(),
            deferred = deferred
        )
        pending.add(req)
        scope.launch {
            delay(7500L)
            if (deferred.isActive) {
                pending.remove(req)
                deferred.complete(null)
            }
        }
        return deferred
    }

    private fun startNextSegment(videoCapture: VideoCapture<Recorder>, session: Int) {
        if (!running || session != sessionId) return
        val index = ++segmentIndex
        val file = File(segmentDir, "seg_${session}_$index.mp4")
        if (file.exists()) file.delete()
        val options = FileOutputOptions.Builder(file).build()
        val pendingRecording = videoCapture.output.prepareRecording(context, options).apply {
            if (hasAudio) withAudioEnabled()
        }
        try {
            val rec = pendingRecording.start(mainExecutor) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    onSegmentFinalized(session, index, file, event)
                }
            }
            recording = rec
            activeSegment = Segment(index, file, System.currentTimeMillis())
            scope.launch {
                delay(segmentDurationMs)
                if (session == sessionId && activeSegment?.index == index) {
                    stopActiveSegment()
                }
            }
        } catch (e: Exception) {
            running = false
            finalizePendingAsNull()
        }
    }

    private fun stopActiveSegment() {
        val rec = recording ?: return
        recording = null
        runCatching { rec.stop() }
        // activeSegment stays until Finalize arrives, but it is no longer "active".
        activeSegment = null
    }

    private fun onSegmentFinalized(session: Int, index: Int, file: File, event: VideoRecordEvent.Finalize) {
        if (session != sessionId) {
            scheduleFileRemoval(file)
            return
        }
        val wasActive = activeSegment?.index == index
        if (wasActive) {
            activeSegment = null
            recording = null
        }
        val valid = file.isFile && file.length() > 2048L && !event.hasError()
        if (valid) {
            finalized.addLast(Segment(index, file, System.currentTimeMillis()))
            // Keep the last three finalized segments available for pending requests.
            while (finalized.size > 3) {
                val old = finalized.removeFirst()
                scheduleFileRemoval(old.file)
            }
        } else {
            scheduleFileRemoval(file)
        }

        // Fulfil every pending request whose "next segment" has now finalized.
        val ready = pending.filter { it.targetIndex <= index }.sortedBy { it.id }
        for (req in ready) {
            pending.remove(req)
            val candidates = finalized.filter { it.index in req.minIndex..req.targetIndex }
            if (candidates.isEmpty()) {
                req.deferred.complete(null)
            } else {
                val captureAt = req.captureAt
                scope.launch {
                    val clip = withContext(Dispatchers.IO) { copyClip(req, candidates, captureAt) }
                    req.deferred.complete(clip)
                }
            }
        }

        if (running) {
            // Start the next segment after a boundary, including when the previous one failed.
            val video = lastCapture
            if (video != null) startNextSegment(video, session)
        }
    }

    private var lastCapture: VideoCapture<Recorder>? = null

    fun startCapture(videoCapture: VideoCapture<Recorder>) {
        start(videoCapture)
    }

    private fun copyClip(req: PendingRequest, candidates: List<Segment>, captureAt: Long): LiveClip? {
        val dir = File(segmentDir, "clip_${req.id}")
        runCatching { dir.deleteRecursively() }
        dir.mkdirs()
        val copied = ArrayList<File>()
        for (seg in candidates) {
            val dst = File(dir, "part_${seg.index.toString().padStart(3, '0')}.mp4")
            try {
                seg.file.copyTo(dst, overwrite = true)
                if (dst.length() > 1024L) copied.add(dst)
            } catch (_: Exception) {
                // Segment was retired or is unreadable; skip it.
            }
        }
        if (copied.isEmpty()) {
            runCatching { dir.deleteRecursively() }
            return null
        }
        var duration = 0L
        for (f in copied) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(f.absolutePath)
                duration += mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                // Duration is also calculated during muxing.
            } finally {
                runCatching { mmr.release() }
            }
        }
        return LiveClip(
            files = copied,
            captureAt = captureAt,
            firstSegmentIndex = candidates.first().index,
            lastSegmentIndex = candidates.last().index,
            durationMs = duration
        )
    }

    private fun finalizePendingAsNull() {
        val list = pending.toList()
        pending.clear()
        list.forEach { it.deferred.complete(null) }
    }

    private fun scheduleFileRemoval(file: File) {
        scope.launch {
            delay(3000L)
            withContext(Dispatchers.IO) { runCatching { file.delete() } }
        }
    }
}
