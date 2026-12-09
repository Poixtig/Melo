package com.qqmusictv.ui.viewmodel

import androidx.core.content.edit
import com.qqmusictv.media.GainProcessor
import com.qqmusictv.ui.background.FluidQuality
import kotlinx.coroutines.flow.update

private val INTENSITY_STEPS = floatArrayOf(0.55f, 1.0f, 2.0f, 3.5f)
private val SCREENSAVER_STEPS = listOf(0, 1, 2, 5, 10, 20, 30, 60, 120)

internal fun intensityKeyFor(mode: NowPlayingBackground): String =
    if (mode == NowPlayingBackground.PROJECTOR) "intensity_projector" else "intensity_dynamic"

fun PlayerViewModel.setSleepTimer(minutes: Int) {
    _state.update { it.copy(sleepTimerEndsAt = System.currentTimeMillis() + minutes * 60_000L, sleepAfterSong = false) }
}

fun PlayerViewModel.setSleepAfterSong() {
    _state.update { it.copy(sleepAfterSong = true, sleepTimerEndsAt = null) }
}

fun PlayerViewModel.cancelSleepTimer() {
    _state.update { it.copy(sleepTimerEndsAt = null, sleepAfterSong = false) }
}

fun PlayerViewModel.dismissMutExpired() {
    _state.update { it.copy(mutExpired = false) }
}

fun PlayerViewModel.cycleBeatIntensity() = stepBeatIntensity(1)

fun PlayerViewModel.stepBeatIntensity(dir: Int) {
    val cur = INTENSITY_STEPS.indexOfFirst { kotlin.math.abs(it - _state.value.beatIntensity) < 0.05f }
        .let { if (it < 0) 1 else it }
    val next = INTENSITY_STEPS[(cur + dir).coerceIn(0, INTENSITY_STEPS.lastIndex)]
    _state.update { it.copy(beatIntensity = next) }
    prefs.edit { putFloat(intensityKeyFor(_state.value.nowPlayingBackground), next) }
}

fun PlayerViewModel.toggleCrossfade() {
    val next = !_state.value.crossfadeEnabled
    _state.update { it.copy(crossfadeEnabled = next) }
    prefs.edit { putBoolean("crossfade_enabled", next) }
}

fun PlayerViewModel.stepFluidQuality(dir: Int) {
    val qualities = FluidQuality.entries
    val next = qualities[(_state.value.fluidQuality.ordinal + dir).coerceIn(0, qualities.lastIndex)]
    _state.update { it.copy(fluidQuality = next) }
    prefs.edit { putString("fluid_quality", next.name) }
}

fun PlayerViewModel.stepNowPlayingBackground(dir: Int) {
    val modes = NowPlayingBackground.entries
    val cur = _state.value.nowPlayingBackground.ordinal
    val next = modes[((cur + dir) % modes.size + modes.size) % modes.size]
    val nextIntensity = prefs.getFloat(intensityKeyFor(next), 1.0f)
    _state.update { it.copy(nowPlayingBackground = next, beatIntensity = nextIntensity) }
    prefs.edit { putString("np_background", next.name) }
}

fun PlayerViewModel.stepOrbSpeed(dir: Int) {
    val steps = floatArrayOf(0.6f, 1.0f, 1.6f)
    val cur = steps.indexOfFirst { kotlin.math.abs(it - _state.value.orbSpeed) < 0.05f }
        .let { if (it < 0) 1 else it }
    val next = steps[(cur + dir).coerceIn(0, steps.lastIndex)]
    _state.update { it.copy(orbSpeed = next) }
    prefs.edit { putFloat("orb_speed", next) }
}

fun PlayerViewModel.stepLyricsScale(dir: Int) {
    val steps = floatArrayOf(0.8f, 1.0f, 1.25f, 1.6f, 2.0f)
    val cur = steps.indexOfFirst { kotlin.math.abs(it - _state.value.lyricsScale) < 0.05f }
        .let { if (it < 0) 2 else it }
    val next = steps[(cur + dir).coerceIn(0, steps.lastIndex)]
    _state.update { it.copy(lyricsScale = next) }
    prefs.edit { putFloat("lyrics_scale", next) }
}

fun PlayerViewModel.toggleArtworkRounded() {
    val next = !_state.value.artworkRounded
    _state.update { it.copy(artworkRounded = next) }
    prefs.edit { putBoolean("artwork_rounded", next) }
}

fun PlayerViewModel.toggleLyricTranslation() {
    val next = !_state.value.showLyricTranslation
    _state.update { it.copy(showLyricTranslation = next) }
    prefs.edit { putBoolean("show_lyric_translation", next) }
}

fun PlayerViewModel.toggleVolumeLeveling() {
    val next = !_state.value.volumeLeveling
    GainProcessor.enabled = next
    _state.update { it.copy(volumeLeveling = next) }
    prefs.edit { putBoolean("volume_leveling", next) }
}

fun PlayerViewModel.toggleScreensaverKeepBackground() {
    val next = !_state.value.screensaverKeepBackground
    _state.update { it.copy(screensaverKeepBackground = next) }
    prefs.edit { putBoolean("screensaver_keep_bg", next) }
}

fun PlayerViewModel.toggleNowPlayingInfo() {
    val next = !_state.value.showNowPlayingInfo
    _state.update { it.copy(showNowPlayingInfo = next) }
    prefs.edit { putBoolean("np_info", next) }
}

fun PlayerViewModel.toggleMotionArtwork() {
    val next = !_state.value.motionArtworkEnabled
    _state.update { it.copy(motionArtworkEnabled = next, motionUrl = if (next) it.motionUrl else null) }
    prefs.edit { putBoolean("motion_art", next) }
    if (next) _state.value.currentSong?.let { loadMotion(it.id) }
}

fun PlayerViewModel.cycleScreensaverTimeout() = stepScreensaverTimeout(1)

fun PlayerViewModel.stepScreensaverTimeout(dir: Int) {
    val cur = SCREENSAVER_STEPS.indexOf(_state.value.screensaverTimeoutMin).coerceAtLeast(0)
    val next = SCREENSAVER_STEPS[(cur + dir).coerceIn(0, SCREENSAVER_STEPS.lastIndex)]
    _state.update { it.copy(screensaverTimeoutMin = next) }
    prefs.edit { putInt("screensaver_min", next) }
}
