package app.grandpaaudio

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Foreground media service: keeps audio going with the screen off, shows the
 * lock-screen/notification controls and answers headset / Bluetooth buttons.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var positions: PositionStore
    private lateinit var deviceTts: DeviceTts
    private val handler = Handler(Looper.getMainLooper())
    private val periodicSave = object : Runnable {
        override fun run() {
            if (session?.player?.isPlaying == true) savePosition()
            handler.postDelayed(this, 5_000)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        positions = PositionStore(this)
        deviceTts = DeviceTts(this)
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("GrandpaAudio/1.1 (Android)")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
        val sources = ChapterDataSource.Factory(this, DefaultDataSource.Factory(this, http), deviceTts)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(sources))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK)  // keep Wi-Fi/CPU awake while streaming
            .setSeekBackIncrementMs(30_000)
            .setSeekForwardIncrementMs(30_000)
            .build()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePosition()
            override fun onIsPlayingChanged(isPlaying: Boolean) = savePosition()
        })
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(Callback())
            .build()
        handler.post(periodicSave)
    }

    private fun savePosition() {
        val p = session?.player ?: return
        val id = p.currentMediaItem?.mediaId ?: return
        positions.save(id, p.currentPosition)
    }

    private inner class Callback : MediaSession.Callback {
        /** Controllers send items by id; rebuild URIs here (local copy if downloaded). */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { Playlists.resolve(this@PlaybackService, it.mediaId) ?: it }.toMutableList()
        )

        /** Headset "play" after the app was closed: resume the last book where it stopped. */
        @OptIn(UnstableApi::class)
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val lib = LibraryRepo.get(this@PlaybackService)
            val (work, idx, pos) = positions.resumeTarget(lib)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(Playlists.items(this@PlaybackService, lib, work), idx, pos)
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePosition()
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        savePosition()
        handler.removeCallbacks(periodicSave)
        session?.run {
            player.release()
            release()
        }
        session = null
        deviceTts.shutdown()
        super.onDestroy()
    }
}
