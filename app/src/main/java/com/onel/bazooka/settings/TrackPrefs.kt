package com.onel.bazooka.settings

import android.content.Context

/**
 * Remembers which audio and subtitle track you picked: per movie first, then as your
 * general preference for movies you haven't opened before. Tracks are remembered by
 * name (e.g. "Track 2 - [English]"), because their numbers differ from file to file.
 */
class TrackPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("bazooka_tracks", Context.MODE_PRIVATE)

    companion object {
        const val OFF = "\u0000off"
    }

    fun audio(mediaKey: String): String? = prefs.getString("a:$mediaKey", null) ?: prefs.getString("ga", null)
    fun subtitle(mediaKey: String): String? = prefs.getString("s:$mediaKey", null) ?: prefs.getString("gs", null)
    fun subtitleFile(mediaKey: String): String? = prefs.getString("x:$mediaKey", null)

    fun saveAudio(mediaKey: String, name: String) {
        prefs.edit().putString("a:$mediaKey", name).putString("ga", name).apply()
    }

    fun saveSubtitle(mediaKey: String, nameOrOff: String) {
        prefs.edit().putString("s:$mediaKey", nameOrOff).putString("gs", nameOrOff).apply()
    }

    fun saveSubtitleFile(mediaKey: String, path: String) {
        prefs.edit().putString("x:$mediaKey", path).apply()
    }

    /** "Track 2 - [English]" and "Track 1 - [English]" are the same language. */
    fun language(name: String): String =
        Regex("\\[(.+?)]").find(name)?.groupValues?.get(1)?.trim()?.lowercase()
            ?: name.substringAfter(" - ", name).trim().lowercase()
}
