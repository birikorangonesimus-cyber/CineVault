package com.onel.bazooka.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Video(
    val uri: Uri,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
)

/** The last list we loaded, so the library can show it at once when you come back from the player. */
object LibraryCache {
    @Volatile var videos: List<Video>? = null
}

/** Reads every video the phone's MediaStore knows about, newest first. */
suspend fun loadLocalVideos(context: Context): List<Video> = withContext(Dispatchers.IO) {
    val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE,
    )
    val videos = mutableListOf<Video>()
    context.contentResolver.query(
        collection, projection, null, null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
        while (c.moveToNext()) {
            videos += Video(
                uri = ContentUris.withAppendedId(collection, c.getLong(idCol)),
                title = c.getString(nameCol).orEmpty().substringBeforeLast('.'),
                durationMs = c.getLong(durCol),
                sizeBytes = c.getLong(sizeCol),
            )
        }
    }
    videos
}

fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
