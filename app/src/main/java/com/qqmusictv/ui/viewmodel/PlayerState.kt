package com.qqmusictv.ui.viewmodel

import com.qqmusictv.i18n.tr
import com.qqmusictv.R

import com.qqmusictv.data.model.Song
import com.qqmusictv.data.network.LyricLine
import com.qqmusictv.ui.background.FluidQuality
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

enum class RepeatMode { Off, One, All }

/**
 * What the Now Playing screen draws behind the card.
 *
 * - [DYNAMIC]: the drifting, album-coloured beat blobs (default).
 * - [PROJECTOR]: the same blobs pulled to the centre on true black, dissolved to black on every
 *   edge, so a projected image has no visible boundary. Halo brightness stays constant with the
 *   beat — only size moves — so the black never pumps.
 * - [BLACK]: plain black, no blobs, no beat.
 */
enum class NowPlayingBackground(private val labelId: Int) {
    DYNAMIC(R.string.msg_012),
    PROJECTOR(R.string.msg_013),
    BLACK(R.string.msg_014),
    ;
    val label: String get() = tr(labelId)


    companion object {
        fun fromName(name: String?): NowPlayingBackground =
            entries.firstOrNull { it.name == name } ?: DYNAMIC
    }
}

data class PlayerState(
    val stationLaunch: StationLaunch? = null,
    val currentSong:      Song?           = null,
    val song:             Song?           = null,
    val isPlaying:        Boolean         = false,
    val progressMs:       Long            = 0L,
    val queue:            List<Song>      = emptyList(),
    val queueIndex:       Int             = 0,
    val lyrics:           List<LyricLine> = emptyList(),
    val lyricsNotice: LyricsNoticePhase = LyricsNoticePhase.Idle,
    val lyricsNoticeSongId: String? = null,
    val lyricsNoticeGeneration: Long = 0L,
    val emptyLyricsNoticeCompletedFor: String? = null,
    val exhaustedEmptyLyricsFor: String? = null,
    val isFullStream:     Boolean         = false,
    val motionUrl:        String?         = null,
    /** A/V-sync EXTRA the user dials on top of everything. 0 normally; the only value shown in the UI. */
    val lyricsOffsetMs:   Long            = 0L,
    /** Automatic A/V sync: add the Bluetooth delta when a BT output is live. */
    val avSyncAuto:       Boolean         = true,
    /** A BT output is currently active. */
    val avOnBluetooth:    Boolean         = false,
    /** Total delay applied to the LYRIC clock: hidden 200 ms baseline (+ BT delta) + extra. */
    val avLyricsMs:       Long            = LYRICS_BASELINE_MS,
    /** Human label for the current audio output. */
    val avOutputLabel:    String          = tr(R.string.msg_015),
    val isShuffled:       Boolean         = false,
    val originalQueue:    List<Song>      = emptyList(),
    val repeatMode:       RepeatMode      = RepeatMode.Off,
    val sleepTimerEndsAt: Long?           = null,
    val sleepAfterSong:   Boolean         = false,
    val mutExpired:       Boolean         = false,
    val beatIntensity:    Float           = 1.0f,
    val userQueue:        List<Song>      = emptyList(),
    val crossfadeEnabled: Boolean         = true,
    /** Idle minutes before the ambient screensaver; 0 = off. */
    val screensaverTimeoutMin: Int        = 10,
    /** What's drawn behind the Now Playing card. */
    val nowPlayingBackground: NowPlayingBackground = NowPlayingBackground.DYNAMIC,
    val fluidQuality: FluidQuality = FluidQuality.POWER_SAVE,
    /**
     * When true, the beat blobs keep running once the screensaver kicks in. Off by default: the
     * screensaver drops to plain black so the extra motion doesn't linger overnight.
     */
    val screensaverKeepBackground: Boolean = false,
    /** Show the clock and the queue/lyrics panel hint on Now Playing. Off = a cleaner, art-only view. */
    val showNowPlayingInfo: Boolean = true,
    /** Animated album art is enabled by default; one bounded, muted decoder at a time. */
    val motionArtworkEnabled: Boolean = false,
    /** Projector orb drift speed: 0.6 slow · 1.0 normal · 1.6 fast. */
    val orbSpeed: Float = 1.0f,
    /** Lyrics font scale: 0.8 extra small · 1.0 small · 1.25 standard · 1.6 large · 2.0 extra large. */
    val lyricsScale: Float = 1.0f,
    /** Rounded (true) vs square (false) album-art corners. */
    val artworkRounded: Boolean = true,
    val showLyricTranslation: Boolean = true,
    /** Accessibility: freeze/minimise background motion. */
    val reduceMotion: Boolean = false,
    /** Low Power Mode: cheaper background rendering (also forces motion art off). */
    val lowPowerMode: Boolean = false,
    /** Volume leveling (loudness AGC) on the audio path. */
    val volumeLeveling: Boolean = false,
    /** Decrypt/buffer in flight — a cold track takes 15-20s, so the UI must say so. */
    val isLoading:        Boolean         = false,
    /** Live radio: continuous stream. Drives the LIVE badge, hides Up Next, disables skip. */
    val isLiveRadio: Boolean              = false,
    /** Station cover, shown on the Now Playing art when a live station is paused. */
    val radioStationArt: String?          = null,
    /** Keep audio playing when the app goes to the background / home is pressed. */
    val backgroundPlayEnabled: Boolean    = false,
    /** True while the activity is in Picture-in-Picture (renders the minimal PiP view). */
    val isInPip:          Boolean         = false,
)

/** Hidden LYRICS baseline: the Fire TV shows the lyric line ~200 ms before you hear the word even over
 *  HDMI, so the lyric clock is always shifted by this. Internal — never surfaced in the UI, so the
 *  menu's "extra" reads 0 normally. The BEAT does NOT get this baseline (it's already aligned on HDMI). */
internal const val LYRICS_BASELINE_MS = 200L
/** Added to BOTH the beat and the lyrics when a Bluetooth output is live (Automatic mode). Bluetooth
 *  delays the actual sound by roughly this much; an estimate, since Android exposes no exact figure. */
internal const val BT_DELTA_MS = 350L

