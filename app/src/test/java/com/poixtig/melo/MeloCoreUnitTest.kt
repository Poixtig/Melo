package com.poixtig.melo

import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.PlaylistSortOrder
import com.poixtig.melo.data.model.QrPollStatus
import com.poixtig.melo.data.source.MeloCoreAlgorithms
import com.poixtig.melo.data.source.MeloLyricParser
import com.poixtig.melo.diag.MeloDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloCoreUnitTest {

    @Test
    fun testNeteaseQrStateMachineAndMusicUValidation() {
        val expired = MeloCoreAlgorithms.evaluateNeteaseQrPoll(800, "二维码不存在或已过期", "")
        assertEquals(QrPollStatus.EXPIRED, expired.status)
        assertFalse(expired.hasValidSessionToken)

        val waiting = MeloCoreAlgorithms.evaluateNeteaseQrPoll(801, "等待扫码", "")
        assertEquals(QrPollStatus.WAITING, waiting.status)

        val scanned = MeloCoreAlgorithms.evaluateNeteaseQrPoll(802, "待确认", "", nickname = "Alice")
        assertEquals(QrPollStatus.SCANNED, scanned.status)
        assertTrue(scanned.message.contains("Alice"))

        // Critical redline: 803 with ONLY NMTID (missing MUSIC_U) must be REJECTED
        val fakeAuth = MeloCoreAlgorithms.evaluateNeteaseQrPoll(803, "授权成功", "NMTID=abc123; __csrf=xyz999")
        assertEquals(QrPollStatus.ERROR, fakeAuth.status)
        assertFalse(fakeAuth.hasValidSessionToken)

        // Valid 803 with non-empty MUSIC_U
        val realAuth = MeloCoreAlgorithms.evaluateNeteaseQrPoll(
            803,
            "授权成功",
            "NMTID=abc123; MUSIC_U=00112233445566778899aabbcc; __csrf=xyz999"
        )
        assertEquals(QrPollStatus.AUTHORIZED, realAuth.status)
        assertTrue(realAuth.hasValidSessionToken)
    }

    @Test
    fun testQqDynamicDjb2GtkComputation() {
        assertEquals(5381L, MeloCoreAlgorithms.computeGtk(""))
        val gtkFromKey = MeloCoreAlgorithms.computeGtk("qm_keyst=Q_H_L_5test123; uin=o123456")
        assertTrue(gtkFromKey > 0L)
        assertTrue(gtkFromKey != 5381L)
        assertEquals(gtkFromKey, MeloCoreAlgorithms.computeGtk("Q_H_L_5test123"))
    }

    @Test
    fun testQqQualityPrefixMappingFixesBrokenM800Flac() {
        val masterChain = MeloCoreAlgorithms.buildQqQualityCandidates(AudioQuality.MASTER)
        assertEquals("RS01", masterChain.first().prefix)
        assertEquals(".flac", masterChain.first().ext)
        val hq = masterChain.first { it.prefix == "M800" }
        assertEquals(".mp3", hq.ext)
        assertFalse(masterChain.any { it.prefix == "M800" && it.ext == ".flac" })
    }

    @Test
    fun testNeteaseFreeTrialDetection() {
        val trial = MeloCoreAlgorithms.detectTrial(0L, 45L)
        assertTrue(trial.isTrial)
        assertEquals(0L, trial.startMs)
        assertEquals(45_000L, trial.endMs)

        val full = MeloCoreAlgorithms.detectTrial(null, null)
        assertFalse(full.isTrial)
    }

    @Test
    fun testBilingualLrcParsingAndBinarySearch() {
        val mainLrc = """
            [00:05.00]Hello world
            [00:12.50]Second line
            [00:25.00]Third line
        """.trimIndent()
        val transLrc = """
            [00:05.10]你好世界
            [00:12.50]第二行
        """.trimIndent()
        val lines = MeloLyricParser.parseBilingualLrc(mainLrc, transLrc)
        assertEquals(3, lines.size)
        assertEquals("你好世界", lines[0].translation)
        assertEquals("第二行", lines[1].translation)
        assertEquals("", lines[2].translation)
        assertEquals(1, MeloLyricParser.findActiveIndex(lines, 15_000L))
        assertEquals(2, MeloLyricParser.findActiveIndex(lines, 30_000L))
    }

    @Test
    fun testFullPlaylistPaginationDedupExceeds100Cap() {
        val page1 = (1..100).map { MeloTrack(id = "t$it", source = MusicSource.QQ, title = "Song $it", artist = "Artist") }
        val page2 = (95..220).map { MeloTrack(id = "t$it", source = MusicSource.QQ, title = "Song $it", artist = "Artist") }
        val merged = MeloCoreAlgorithms.mergeDeduplicatedTracks(listOf(page1, page2))
        assertEquals(220, merged.size)
        assertEquals("t220", MeloCoreAlgorithms.sortTracks(merged, PlaylistSortOrder.REVERSE).first().id)
    }

    @Test
    fun testDiagnosticsSanitizerMasksAllSecrets() {
        val raw = "Cookie: MUSIC_U=abcdef1234567890; __csrf=secretcsrf99; qm_keyst=Q_H_L_99887766; psrf_qqrefresh_token=ref12345678"
        val clean = MeloDiagnostics.sanitize(raw)
        assertFalse(clean.contains("abcdef1234567890"))
        assertFalse(clean.contains("secretcsrf99"))
        assertFalse(clean.contains("Q_H_L_99887766"))
        assertFalse(clean.contains("ref12345678"))
        assertTrue(clean.contains("***"))
    }
}
