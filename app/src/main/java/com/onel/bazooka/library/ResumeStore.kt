package com.onel.bazooka.library

import android.content.Context
import android.net.Uri
import com.onel.bazooka.network.SmbAuth

/**
 * Remembers where you stopped in each video. Network files are keyed without
 * the password, so the same movie resumes whichever way you opened it.
 */
class ResumeStore(context: Context) {
    private val prefs = context.getSharedPreferences("bazooka_resume", Context.MODE_PRIVATE)

    private fun key(uri: Uri) = SmbAuth.stripped(uri.toString())

    fun position(uri: Uri): Long = prefs.getLong("p:${key(uri)}", 0L)

    /** 0..1, or null when there is nothing to resume. */
    fun progress(uri: Uri): Float? {
        val len = prefs.getLong("l:${key(uri)}", 0L)
        val pos = position(uri)
        return if (len > 0 && pos > 0) (pos.toFloat() / len).coerceIn(0f, 1f) else null
    }

    /** True once you've watched (almost) all of it, or marked it watched yourself. */
    fun isWatched(uri: Uri): Boolean = prefs.getBoolean("w:${key(uri)}", false)

    fun setWatched(uri: Uri, watched: Boolean) {
        val k = key(uri)
        val e = prefs.edit()
        if (watched) e.putBoolean("w:$k", true).remove("p:$k").remove("l:$k") else e.remove("w:$k")
        e.apply()
    }

    fun save(uri: Uri, positionMs: Long, lengthMs: Long) {
        if (lengthMs <= 0) return
        val k = key(uri)
        val e = prefs.edit()
        // Barely started, or basically finished: forget it so the next play starts fresh.
        if (positionMs < 5_000 || positionMs > lengthMs * 0.95 || lengthMs - positionMs < 30_000) {
            e.remove("p:$k").remove("l:$k")
            // reaching the end counts as watched (just starting out does not)
            if (positionMs >= 5_000) e.putBoolean("w:$k", true)
        } else {
            e.putLong("p:$k", positionMs).putLong("l:$k", lengthMs)
        }
        e.apply()
    }
}
