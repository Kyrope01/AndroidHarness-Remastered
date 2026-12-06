package com.kyrope.aht.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri

/**
 * Chat mode has no file or shell tools, so an attached video reaches the model the
 * only way a vision model can see it: as stills. [extract] samples evenly spaced
 * frames and hands back plain bitmaps; the caller stores them as ordinary image
 * attachments captioned with their timestamps, so the frames read to the model like
 * photos with a timecode.
 */
object VideoFrames {

    /** Frames per video, kept low: every frame costs the model's vision budget. */
    const val MAX_FRAMES = 6

    /** Longest edge of a frame; 768 is one vision tile for most models. */
    const val MAX_EDGE = 768

    data class Frame(val bitmap: Bitmap, val timeMs: Long)

    fun isVideo(name: String, mime: String?): Boolean =
        (mime != null && mime != "application/octet-stream" && mime.startsWith("video/", ignoreCase = true)) ||
            name.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "m4v", "mov", "mkv", "webm", "avi", "3gp", "3g2", "mpeg", "mpg", "mpe",
        "wmv", "flv", "f4v", "ts", "m2ts", "mts", "ogv", "ogm", "vob", "asf", "divx", "hevc",
    )

    /**
     * Up to [maxFrames] evenly spaced stills from [uri], longest edge at most [maxEdge].
     * Empty when the clip can't be decoded at all (corrupt, unsupported codec).
     * Runs on a background thread; each returned bitmap is freshly allocated.
     */
    fun extract(context: Context, uri: Uri, maxFrames: Int = MAX_FRAMES, maxEdge: Int = MAX_EDGE): List<Frame> {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return emptyList()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(pfd.fileDescriptor)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val count = frameCount(durationMs, maxFrames)
            val frames = ArrayList<Frame>(count)
            for (i in 0 until count) {
                val atMs = if (durationMs > 0) ((i + 0.5) * durationMs / count).toLong() else 0L
                val bitmap = try {
                    retriever.getScaledFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxEdge, maxEdge)
                } catch (e: Exception) {
                    null
                }
                if (bitmap != null) frames += Frame(bitmap, atMs)
            }
            return frames
        } catch (e: Exception) {
            return emptyList()
        } finally {
            runCatching { retriever.release() }
            runCatching { pfd.close() }
        }
    }

    /** One frame per 2 s, floored at 3, capped at [maxFrames]; unknown duration yields 4. */
    internal fun frameCount(durationMs: Long, maxFrames: Int): Int {
        if (maxFrames <= 0) return 0
        if (durationMs <= 0) return minOf(4, maxFrames)
        return ((durationMs / 2000).toInt() + 1).coerceIn(minOf(3, maxFrames), maxFrames)
    }

    /** `83` → "1:23"; hour-sized clips roll over to "1:02:03". */
    internal fun timecode(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
