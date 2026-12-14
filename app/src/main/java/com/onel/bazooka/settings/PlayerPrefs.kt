package com.onel.bazooka.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small player preferences that outlive a single movie. */
class PlayerPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("bazooka_settings", Context.MODE_PRIVATE)

    /** Index into the player's list of video-size modes (Fit, Fill, Stretch, ...). */
    var aspectIndex: Int
        get() = prefs.getInt("aspect_index", 0)
        set(value) = prefs.edit().putInt("aspect_index", value).apply()

    /** 0 = follow the phone's sensor (even if system auto-rotate is off), 1 = landscape, 2 = portrait. */
    var orientationIndex: Int
        get() = prefs.getInt("orientation_index", 0)
        set(value) = prefs.edit().putInt("orientation_index", value).apply()

    /** The Series view has its own sort order, separate from the movies one. */
    var seriesSort: Int
        get() = prefs.getInt("series_sort", 0)
        set(value) = prefs.edit().putInt("series_sort", value).apply()

    /** 0 = Movies, 1 = Series: which one the library opens on. */
    var libraryView: Int
        get() = prefs.getInt("library_view", 0)
        set(value) = prefs.edit().putInt("library_view", value).apply()

    /** Which sort order the library uses (index into its list of options). */
    var librarySort: Int
        get() = prefs.getInt("library_sort", 0)
        set(value) = prefs.edit().putInt("library_sort", value).apply()

    private val _showInfo = MutableStateFlow(prefs.getBoolean("show_info", false))
    /** Shows data read, startup time etc. over the video, for figuring out slow network playback. */
    val showInfo: StateFlow<Boolean> = _showInfo.asStateFlow()

    fun setShowInfo(value: Boolean) {
        _showInfo.value = value
        prefs.edit().putBoolean("show_info", value).apply()
    }
}
