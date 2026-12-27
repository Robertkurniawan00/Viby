package com.viby.music.data.offline

import com.viby.music.ui.util.formatSampleRateLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioImporterTest {

    @Test
    fun isLocalTrackId_detectsPrefixAccurately() {
        assertTrue(LocalAudioImporter.isLocalTrackId("local_a1b2c3d4e5f6"))
        assertFalse(LocalAudioImporter.isLocalTrackId("dQw4w9WgXcQ"))
        assertFalse(LocalAudioImporter.isLocalTrackId(""))
    }

    @Test
    fun buildLocalCodecLabel_formatsLosslessAndLossyTracksHonestly() {
        assertEquals(
            "FLAC 1120K • 96kHz",
            LocalAudioImporter.buildLocalCodecLabel("track.flac", "audio/flac", 1120, 96000)
        )
        assertEquals(
            "WAV • 44.1kHz",
            LocalAudioImporter.buildLocalCodecLabel("master.wav", "audio/x-wav", 0, 44100)
        )
        assertEquals(
            "OPUS 160K • 48kHz",
            LocalAudioImporter.buildLocalCodecLabel("song.opus", "audio/opus", 160, 48000)
        )
        assertEquals(
            "ALAC 920K • 88.2kHz",
            LocalAudioImporter.buildLocalCodecLabel("hi.alac", "audio/mp4", 920, 88200)
        )
        assertEquals(
            "MP3 320K • 44.1kHz",
            LocalAudioImporter.buildLocalCodecLabel("classic.mp3", "audio/mpeg", 320, 44100)
        )
        assertEquals(
            "OGG 192K • 192kHz",
            LocalAudioImporter.buildLocalCodecLabel("ambient.ogg", "audio/ogg", 192, 192000)
        )
    }

    @Test
    fun formatSampleRateLabel_handlesStandardAndInvalidRates() {
        assertEquals("44.1kHz", formatSampleRateLabel(44100))
        assertEquals("48kHz", formatSampleRateLabel(48000))
        assertEquals("88.2kHz", formatSampleRateLabel(88200))
        assertEquals("96kHz", formatSampleRateLabel(96000))
        assertEquals("176.4kHz", formatSampleRateLabel(176400))
        assertEquals("192kHz", formatSampleRateLabel(192000))
        assertEquals("32kHz", formatSampleRateLabel(32000))
        assertEquals("", formatSampleRateLabel(0))
        assertEquals("", formatSampleRateLabel(-1))
    }
}
