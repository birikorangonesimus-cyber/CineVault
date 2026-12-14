package com.onel.bazooka.network

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import androidx.core.net.toUri
import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia

data class NetEntry(
    val url: String,        // no credentials in it; add with SmbAuth.authed() when opening
    val name: String,
    val isFolder: Boolean,
)

private val videoExt = setOf(
    "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "ts", "mpg", "mpeg", "3gp", "mts", "m2ts"
)

/**
 * Lists one folder of a network share with libVLC's own SMB/NFS/FTP/HTTP
 * access modules, so any scheme VLC understands works here, not only smb://.
 */
suspend fun listFolder(libVLC: LibVLC, url: String): Result<List<NetEntry>> =
    withContext(Dispatchers.IO) {
        runCatching {
            val media = Media(libVLC, SmbAuth.authed(url).toUri())
            try {
                media.parse(IMedia.Parse.ParseNetwork)
                val subs = media.subItems()
                val out = mutableListOf<NetEntry>()
                try {
                    for (i in 0 until subs.count) {
                        val item = subs.getMediaAt(i)
                        try {
                            val itemUrl = SmbAuth.stripped(item.uri.toString())
                            val name = item.getMeta(IMedia.Meta.Title)
                                ?: Uri.decode(itemUrl.trimEnd('/').substringAfterLast('/'))
                            val isFolder = item.type == IMedia.Type.Directory
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (isFolder || ext in videoExt) out += NetEntry(itemUrl, name, isFolder)
                        } finally {
                            item.release()
                        }
                    }
                } finally {
                    subs.release()
                }
                // folders first, then A-Z
                out.sortedWith(compareByDescending<NetEntry> { it.isFolder }.thenBy { it.name.lowercase() })
            } finally {
                media.release()
            }
        }
    }
