package com.onel.bazooka

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import com.onel.bazooka.library.ResumeStore
import com.onel.bazooka.session.SessionManager
import com.onel.bazooka.settings.Haptics
import com.onel.bazooka.settings.PlayerPrefs
import com.onel.bazooka.settings.ProfileStore
import com.onel.bazooka.settings.ThemeStore
import com.onel.bazooka.settings.TrackPrefs
import org.videolan.libvlc.LibVLC

/**
 * App-wide singletons. One LibVLC instance is shared by the player and the
 * network browser (creating several is slow and wastes memory).
 */
class BazookaApp : Application(), SingletonImageLoader.Factory {

    lateinit var libVLC: LibVLC
        private set
    lateinit var haptics: Haptics
        private set
    lateinit var resume: ResumeStore
        private set
    lateinit var themeStore: ThemeStore
        private set
    lateinit var session: SessionManager
        private set
    lateinit var profile: ProfileStore
        private set
    lateinit var playerPrefs: PlayerPrefs
        private set
    lateinit var trackPrefs: TrackPrefs
        private set

    override fun onCreate() {
        super.onCreate()
        libVLC = LibVLC(
            this,
            arrayListOf(
                "--network-caching=1500",   // ms of buffer for SMB/NFS streams
                "--file-caching=300",
                "--audio-time-stretch"      // keeps audio pitch right when sync nudges speed later
            )
        )
        haptics = Haptics(this)
        resume = ResumeStore(this)
        themeStore = ThemeStore(this)
        profile = ProfileStore(this)
        playerPrefs = PlayerPrefs(this)
        trackPrefs = TrackPrefs(this)
        session = SessionManager(this, profile)
    }

    // Coil: lets the library grid show a frame from each video as its poster
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
}

val android.content.Context.bazooka: BazookaApp
    get() = applicationContext as BazookaApp
