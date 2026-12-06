package com.kyrope.aht.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic coverage for the chat video-frame sampler; the retriever itself needs a device. */
class VideoFramesTest {

    @Test
    fun `recognizes videos by mime type`() {
        assertTrue(VideoFrames.isVideo("clip.bin", "video/mp4"))
        assertTrue(VideoFrames.isVideo("clip.bin", "video/webm"))
        assertTrue(VideoFrames.isVideo("clip.bin", "VIDEO/QUICKTIME"))
        assertFalse(VideoFrames.isVideo("photo.jpg", "image/jpeg"))
        assertFalse(VideoFrames.isVideo("song.mp3", "audio/mpeg"))
    }

    @Test
    fun `falls back to extension for unknown mime`() {
        assertTrue(VideoFrames.isVideo("recording.MOV", null))
        assertTrue(VideoFrames.isVideo("recording.mkv", "application/octet-stream"))
        assertFalse(VideoFrames.isVideo("notes.txt", null))
        assertFalse(VideoFrames.isVideo("archive.zip", null))
    }

    @Test
    fun `frame count is one frame per 2 seconds, clamped`() {
        assertEquals(4, VideoFrames.frameCount(0, 10))          // unknown duration
        assertEquals(3, VideoFrames.frameCount(1_000, 10))        // floor of 3
        assertEquals(6, VideoFrames.frameCount(10_000, 10))
        assertEquals(10, VideoFrames.frameCount(120_000, 10))     // capped
        assertEquals(2, VideoFrames.frameCount(500_000, 2))       // caller's lower budget
    }

    @Test
    fun `timecode formats minutes and hours`() {
        assertEquals("0:00", VideoFrames.timecode(0))
        assertEquals("0:07", VideoFrames.timecode(7_200))
        assertEquals("1:23", VideoFrames.timecode(83_000))
        assertEquals("1:02:03", VideoFrames.timecode(3_723_000))
    }
}
