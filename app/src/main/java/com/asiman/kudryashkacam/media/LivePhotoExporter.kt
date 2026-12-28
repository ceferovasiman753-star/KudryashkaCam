package com.asiman.kudryashkacam.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Builds a Live Photo bundle from ring-buffer segments:
 *  - concatenates MP4 segments without re-encoding (MediaExtractor + MediaMuxer);
 *  - embeds the resulting MP4 and Google Motion Photo XMP into the still JPEG.
 *
 * The embedded JPEG opens as a regular photo everywhere and as a motion photo in
 * galleries that understand the Motion Photo / MicroVideo XMP format.
 */
object LivePhotoExporter {

    data class MuxResult(val durationMs: Long, val fileSize: Long, val videoSegments: Int, val videoRotation: Int)

    fun concatSegments(segments: List<File>, outFile: File): MuxResult {
        if (segments.isEmpty()) throw IllegalArgumentException("Нет сегментов для склейки")
        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()

        data class Opened(val extractor: MediaExtractor, val videoTrack: Int, val audioTrack: Int)

        val opened = ArrayList<Opened>()
        var rotation = 0
        try {
            for (file in segments) {
                val ex = MediaExtractor()
                try {
                    ex.setDataSource(file.absolutePath)
                    var vTrack = -1
                    var aTrack = -1
                    for (i in 0 until ex.trackCount) {
                        val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                        if (vTrack < 0 && mime.startsWith("video/")) vTrack = i
                        if (aTrack < 0 && mime.startsWith("audio/")) aTrack = i
                    }
                    if (vTrack >= 0) {
                        opened.add(Opened(ex, vTrack, aTrack))
                    } else {
                        ex.release()
                    }
                } catch (e: Exception) {
                    ex.release()
                }
            }
            if (opened.isEmpty()) throw IllegalStateException("Не удалось прочитать ни один видеофрагмент")

            val first = opened.first()
            val firstVideoFormat = first.extractor.getTrackFormat(first.videoTrack)
            val hasAudio = first.audioTrack >= 0
            rotation = firstVideoFormat.getIntegerOrDefault(MediaFormat.KEY_ROTATION, 0)
            if (rotation == 0) {
                rotation = probeRotation(segments.first())
            }

            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(firstVideoFormat)
            val outAudioTrack = if (hasAudio) {
                muxer.addTrack(first.extractor.getTrackFormat(first.audioTrack))
            } else -1
            if (rotation != 0) muxer.setOrientationHint(rotation)
            muxer.start()

            val buffer = ByteBuffer.allocateDirect(16 * 1024 * 1024).order(ByteOrder.nativeOrder())
            val info = MediaCodec.BufferInfo()
            var videoOffsetUs = 0L
            var audioOffsetUs = 0L
            var videoEndUs = 0L
            var audioEndUs = 0L

            try {
                for ((segIndex, op) in opened.withIndex()) {
                    copyTrack(
                        op.extractor, op.videoTrack, muxer, outVideoTrack, buffer, info,
                        if (segIndex == 0) 0L else videoOffsetUs + 1000L,
                        onEnd = { endUs -> videoEndUs = endUs }
                    )
                    val newVideoOffset = videoEndUs
                    if (hasAudio && op.audioTrack >= 0) {
                        copyTrack(
                            op.extractor, op.audioTrack, muxer, outAudioTrack, buffer, info,
                            if (segIndex == 0) 0L else audioOffsetUs + 1000L,
                            onEnd = { endUs -> audioEndUs = endUs }
                        )
                        audioOffsetUs = audioEndUs
                    }
                    videoOffsetUs = newVideoOffset
                }
            } finally {
                runCatching { muxer.stop() }
                runCatching { muxer.release() }
            }
            val durationUs = max(videoEndUs, audioEndUs)
            val size = outFile.length()
            if (size <= 1024L) throw IllegalStateException("Склеенный motion-фрагмент пуст")
            return MuxResult(
                durationMs = durationUs / 1000L,
                fileSize = size,
                videoSegments = opened.size,
                videoRotation = rotation
            )
        } finally {
            opened.forEach { runCatching { it.extractor.release() } }
        }
    }

    private fun copyTrack(
        extractor: MediaExtractor,
        srcTrack: Int,
        muxer: MediaMuxer,
        dstTrack: Int,
        buffer: ByteBuffer,
        info: MediaCodec.BufferInfo,
        offsetUs: Long,
        onEnd: (Long) -> Unit
    ) {
        extractor.selectTrack(srcTrack)
        extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        var lastPts = 0L
        var lastDuration = 1000L
        var wrote = 0
        while (true) {
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val sampleTime = extractor.sampleTime
            if (sampleTime < 0) break
            val flags = extractor.sampleFlags
            info.offset = 0
            info.size = size
            info.flags = flags
            info.presentationTimeUs = offsetUs + sampleTime
            if (info.presentationTimeUs < 0) info.presentationTimeUs = offsetUs
            muxer.writeSampleData(dstTrack, buffer, info)
            lastPts = sampleTime
            lastDuration = 1000L
            wrote++
            if (!extractor.advance()) break
        }
        extractor.unselectTrack(srcTrack)
        if (wrote == 0) {
            onEnd(offsetUs)
        } else {
            onEnd(offsetUs + lastPts + lastDuration)
        }
    }

    /**
     * Builds an embedded motion photo JPEG: original JPEG + XMP APP1 + appended MP4.
     * The XMP is inserted right after SOI so EXIF and image data remain intact.
     */
    fun buildMotionPhoto(jpegFile: File, motionMp4: File, outFile: File) {
        val jpeg = jpegFile.readBytes()
        if (jpeg.size < 4 || (jpeg[0].toInt() and 0xFF) != 0xFF || (jpeg[1].toInt() and 0xFF) != 0xD8) {
            throw IllegalArgumentException("Основной кадр Live Photo не является JPEG")
        }
        val mp4Size = motionMp4.length()
        val xmp = buildXmp(mp4Size).toByteArray(Charsets.UTF_8)
        val nsHeader = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.UTF_8)
        val segmentLength = 2 + nsHeader.size + xmp.size
        if (segmentLength > 65533) throw IllegalStateException("XMP-пакет слишком большой для JPEG APP1")

        outFile.parentFile?.mkdirs()
        outFile.outputStream().buffered(256 * 1024).use { out ->
            out.write(0xFF)
            out.write(0xD8)
            out.write(0xFF)
            out.write(0xE1)
            out.write((segmentLength shr 8) and 0xFF)
            out.write(segmentLength and 0xFF)
            out.write(nsHeader)
            out.write(xmp)
            out.write(jpeg, 2, jpeg.size - 2)
            motionMp4.inputStream().use { it.copyTo(out, 256 * 1024) }
        }
        if (outFile.length() != jpeg.size + 2 + segmentLength + mp4Size) {
            throw IllegalStateException("Размер встроенного motion photo не совпал с расчётным")
        }
    }

    fun buildXmp(mp4Size: Long): String {
        val pad = "\n" + " ".repeat(80)
        return buildString {
            append("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
            append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"KudryashkaCam Live\">\n")
            append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
            append("  <rdf:Description rdf:about=\"\"\n")
            append("    xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\"\n")
            append("    xmlns:Container=\"http://ns.google.com/photos/1.0/container/\"\n")
            append("    xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\"\n")
            append("    GCamera:MicroVideo=\"1\"\n")
            append("    GCamera:MicroVideoVersion=\"1\"\n")
            append("    GCamera:MicroVideoOffset=\"$mp4Size\"\n")
            append("    GCamera:MicroVideoPresentationTimestampUs=\"0\"\n")
            append("    GCamera:MotionPhoto=\"1\"\n")
            append("    GCamera:MotionPhotoVersion=\"1\"\n")
            append("    GCamera:MotionPhotoPresentationTimestampUs=\"0\">\n")
            append("   <Container:Directory>\n")
            append("    <rdf:Seq>\n")
            append("     <rdf:li rdf:parseType=\"Resource\">\n")
            append("      <Container:Item Item:Mime=\"video/mp4\" Item:Semantic=\"MotionPhoto\" Item:Length=\"$mp4Size\" Item:Padding=\"0\"/>\n")
            append("     </rdf:li>\n")
            append("    </rdf:Seq>\n")
            append("   </Container:Directory>\n")
            append("  </rdf:Description>\n")
            append(" </rdf:RDF>\n")
            append("</x:xmpmeta>$pad$pad$pad$pad")
            append("<?xpacket end=\"w\"?>")
        }
    }

    fun probeDurationMs(file: File): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun probeRotation(file: File): Int {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default
}
