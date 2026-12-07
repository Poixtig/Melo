package com.poixtig.melo.data.prefs

import android.content.Context
import com.poixtig.melo.data.model.AmbientBgMode
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.PlayMode
import com.poixtig.melo.data.model.PlaylistSortOrder

class MeloPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("melo_prefs_v1", Context.MODE_PRIVATE)

    var activeSource: MusicSource
        get() = MusicSource.entries.firstOrNull { it.id == prefs.getString("active_source", "netease") } ?: MusicSource.NETEASE
        set(value) = prefs.edit().putString("active_source", value.id).apply()

    var audioQuality: AudioQuality
        get() = AudioQuality.fromId(prefs.getString("audio_quality", AudioQuality.LOSSLESS.id))
        set(value) = prefs.edit().putString("audio_quality", value.id).apply()

    var ambientBgMode: AmbientBgMode
        get() = AmbientBgMode.fromId(prefs.getString("ambient_bg", AmbientBgMode.AURORA.id))
        set(value) = prefs.edit().putString("ambient_bg", value.id).apply()

    var playMode: PlayMode
        get() = PlayMode.entries.firstOrNull { it.id == prefs.getString("play_mode", PlayMode.SEQUENCE.id) } ?: PlayMode.SEQUENCE
        set(value) = prefs.edit().putString("play_mode", value.id).apply()

    var crossSourceRescue: Boolean
        get() = prefs.getBoolean("cross_source_rescue", true)
        set(value) = prefs.edit().putBoolean("cross_source_rescue", value).apply()

    var stopOnBackground: Boolean
        get() = prefs.getBoolean("stop_on_background", true)
        set(value) = prefs.edit().putBoolean("stop_on_background", value).apply()

    var showStatsHud: Boolean
        get() = prefs.getBoolean("show_stats_hud", false)
        set(value) = prefs.edit().putBoolean("show_stats_hud", value).apply()

    fun getPlaylistSort(playlistKey: String): PlaylistSortOrder =
        PlaylistSortOrder.fromId(prefs.getString("sort_$playlistKey", PlaylistSortOrder.DEFAULT.id))

    fun setPlaylistSort(playlistKey: String, order: PlaylistSortOrder) {
        prefs.edit().putString("sort_$playlistKey", order.id).apply()
    }
}
