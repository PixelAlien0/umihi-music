package ca.ilianokokoro.umihi.music.audio

import android.app.PendingIntent
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import ca.ilianokokoro.umihi.music.MainActivity
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.cache.ExoCache
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper
import ca.ilianokokoro.umihi.music.core.managers.PlayerManager
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeStatsTracker
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalSongDataSource
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import ca.ilianokokoro.umihi.music.data.repositories.PlaylistRepository
import ca.ilianokokoro.umihi.music.data.repositories.SongRepository
import ca.ilianokokoro.umihi.music.extensions.cappedTo
import ca.ilianokokoro.umihi.music.extensions.isAvailable
import ca.ilianokokoro.umihi.music.extensions.toSong
import ca.ilianokokoro.umihi.music.models.PlaybackAudioInfo
import ca.ilianokokoro.umihi.music.widget.UmihiMusicWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.uuid.Uuid

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private lateinit var sessionPlayer: Player
    private lateinit var datastoreRepository: DatastoreRepository
    private var currentAudioSessionId = C.AUDIO_SESSION_ID_UNSET
    private lateinit var songRepository: SongRepository
    private lateinit var playlistRepository: PlaylistRepository
    private lateinit var localSongRepository: LocalSongDataSource
    private lateinit var queuePersistenceManager: QueuePersistenceManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentVolumePercent: Int = Constants.Player.Volume.DEFAULT_PERCENT
    private val retriedMediaIds = mutableSetOf<String>()

    private lateinit var callback: UmihiMediaLibraryCallback


    override fun onCreate() {
        super.onCreate()

        val container = applicationContext.appContainer
        datastoreRepository = container.datastoreRepository
        playlistRepository = container.playlistRepository
        songRepository = container.songRepository
        localSongRepository = container.database.songRepository()
        queuePersistenceManager = QueuePersistenceManager(
            scope = serviceScope,
            datastoreRepository = datastoreRepository,
            playbackHistoryDao = container.database.playbackHistoryDao(),
        )

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(Util.getUserAgent(this, packageName))

        val defaultDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(ExoCache.getInstance(applicationContext).cache)
            .setUpstreamDataSourceFactory(defaultDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val resolvingFactory = YoutubeDataSourceFactory(application, cacheDataSourceFactory)

        val audioOffloadPreferences =
            TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                .setIsGaplessSupportRequired(true)
                .setIsSpeedChangeSupportRequired(true)
                .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .setDeviceVolumeControlEnabled(true)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .build()

        player.preloadConfiguration =
            ExoPlayer.PreloadConfiguration(Constants.Player.PRELOAD_DURATION)

        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?
                ) {
                    PlayerManager.updatePlaybackInfo(
                        PlaybackAudioInfo(
                            format = Constants.ExoPlayer.AUDIO_MIME_MAP[format.sampleMimeType]
                                ?: format.sampleMimeType,
                            sampleRate = format.sampleRate
                                .takeIf { it != Format.NO_VALUE },
                            bitrate = format.bitrate
                                .takeIf { it != Format.NO_VALUE },
                            channelCount = format.channelCount
                                .takeIf { it != Format.NO_VALUE }
                        )
                    )
                }
            }
        )

        sessionPlayer = AlwaysAvailableSkipCommandsPlayer(player)

        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(audioOffloadPreferences)
                .build()

        serviceScope.launch {
            try {
                val settings = datastoreRepository.settings.first()
                val mode = if (settings.useAudioOffload) {
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                } else {
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                }
                withContext(Dispatchers.Main) {
                    if (!::player.isInitialized) return@withContext
                    player.trackSelectionParameters =
                        player.trackSelectionParameters
                            .buildUpon()
                            .setAudioOffloadPreferences(
                                player.trackSelectionParameters.audioOffloadPreferences
                                    .buildUpon()
                                    .setAudioOffloadMode(mode)
                                    .build()
                            )
                            .build()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                printe(message = "Failed to apply audio offload setting", exception = e)
            }
        }

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int
            ) {
                retriedMediaIds.clear()
                if (mediaItem != null && !mediaItem.isAvailable) {
                    skipToNextAvailableItem()
                    return
                }

                PlayerManager.updatePlaybackInfo(PlaybackAudioInfo())
                updateCurrentMediaItemThumbnail(mediaItem)
                updateWidgetFromPlayer()
                queuePersistenceManager.scheduleSave(player)
                val songId = mediaItem?.mediaId ?: return
                queuePersistenceManager.recordHistory(mediaItem.toSong())
                serviceScope.launch {
                    try {
                        val settings = datastoreRepository.getSettings()
                        YoutubeStatsTracker.onPlaybackStarted(songId, settings)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        printe(message = "Failed to track playback start", exception = e)
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    retriedMediaIds.clear()
                }
                if (playbackState == Player.STATE_IDLE) {
                    YoutubeStatsTracker.stopPlaybackTracking()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    queuePersistenceManager.scheduleSave(player)
                }
                updateWidgetFromPlayer()
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                queuePersistenceManager.scheduleSave(player)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                queuePersistenceManager.scheduleSave(player)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                queuePersistenceManager.scheduleSave(player)
            }

            override fun onPlayerError(error: PlaybackException) {
                val mediaId = player.currentMediaItem?.mediaId
                val isRecoverableSourceError = error.errorCode in RECOVERABLE_ERROR_CODES
                if (mediaId != null && isRecoverableSourceError && retriedMediaIds.add(mediaId)) {
                    val index = player.currentMediaItemIndex.coerceAtLeast(0)
                    val position = player.currentPosition.coerceAtLeast(0L)
                    serviceScope.launch {
                        runCatching {
                            localSongRepository.clearStreamUrl(mediaId)
                        }
                        withContext(Dispatchers.Main) {
                            if (::player.isInitialized && player.currentMediaItem?.mediaId == mediaId) {
                                player.seekTo(index, position)
                                player.prepare()
                                player.play()
                            }
                        }
                    }
                    return
                }

                printe(
                    message = "Playback error: ${error.errorCodeName} (${error.errorCode})",
                    exception = error
                )

                Toast.makeText(applicationContext, error.message, Toast.LENGTH_LONG).show()
                if (player.hasNextMediaItem()) {
                    skipToNextAvailableItem()
                }
            }

            // Expose audio session ID for third-party equalizer apps
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (currentAudioSessionId == audioSessionId) {
                    return
                }

                if (currentAudioSessionId > 0) {
                    sendBroadcast(
                        Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, currentAudioSessionId)
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                        }
                    )
                }

                currentAudioSessionId = audioSessionId

                if (audioSessionId > 0) {
                    try {
                        loudnessEnhancer?.release()
                        loudnessEnhancer = null
                        loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                        applyAppVolume(currentVolumePercent)
                    } catch (e: Exception) {
                        loudnessEnhancer = null
                        printe(
                            message = "Failed to initialize LoudnessEnhancer: ${e.message}",
                            exception = e
                        )
                    }
                    sendBroadcast(
                        Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                        }
                    )
                }
            }
        })

        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        callback = UmihiMediaLibraryCallback(
            service = this,
            serviceScope = serviceScope,
            datastoreRepository = datastoreRepository,
            songRepository = songRepository,
            playlistRepository = playlistRepository
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, sessionPlayer, callback)
            .setSessionActivity(pendingIntent)
            .setBitmapLoader(CacheBitmapLoader(DataSourceBitmapLoader.Builder(this).build()))
            .build()

        callback.setMediaLibrarySession(mediaLibrarySession!!)
        player.addListener(callback)

        PlayerManager.registerPlaybackService(this)
        queuePersistenceManager.restore(
            player = player,
            onSpeedPitchRestored = PlayerManager::setInitialPlaybackParameters,
            onVolumeRestored = { volume ->
                PlayerManager.setInitialVolume(volume)
                applyAppVolume(volume)
            },
        )
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        if (::player.isInitialized) {
            player.skipSilenceEnabled = enabled
        }
    }

    fun getAudioSessionId(): Int = currentAudioSessionId

    fun applyAppVolume(volumePercent: Int) {
        currentVolumePercent = volumePercent.coerceIn(
            Constants.Player.Volume.MIN_PERCENT,
            Constants.Player.Volume.MAX_PERCENT
        )
        if (!::player.isInitialized) return

        if (currentVolumePercent <= Constants.Player.Volume.BOOST_THRESHOLD) {
            player.volume = currentVolumePercent / 100f
            try {
                loudnessEnhancer?.setTargetGain(0)
                loudnessEnhancer?.enabled = true
            } catch (e: Exception) {
                printe(
                    message = "Failed to reset LoudnessEnhancer target gain: ${e.message}",
                    exception = e
                )
            }
        } else {
            player.volume = 1.0f
            val boostPercent = currentVolumePercent - Constants.Player.Volume.BOOST_THRESHOLD
            val gainMb = boostPercent * 10
            try {
                loudnessEnhancer?.setTargetGain(gainMb)
                loudnessEnhancer?.enabled = true
            } catch (e: Exception) {
                printe(
                    message = "Failed to set LoudnessEnhancer target gain: ${e.message}",
                    exception = e
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            UmihiMusicWidgetProvider.ACTION_PLAY_PAUSE -> if (::player.isInitialized) {
                if (player.isPlaying) player.pause() else player.play()
            }
            UmihiMusicWidgetProvider.ACTION_NEXT -> if (::player.isInitialized) {
                player.seekToNextMediaItem()
                player.prepare()
            }
            UmihiMusicWidgetProvider.ACTION_PREVIOUS -> if (::player.isInitialized) {
                player.seekToPreviousMediaItem()
                player.prepare()
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun updateWidgetFromPlayer(artworkBytes: ByteArray? = null) {
        if (!::player.isInitialized) return
        val item = player.currentMediaItem
        val bytes = artworkBytes ?: item?.mediaMetadata?.artworkData
        val bitmap = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
        UmihiMusicWidgetProvider.updateAll(
            context = applicationContext,
            title = item?.mediaMetadata?.title?.toString(),
            artist = item?.mediaMetadata?.artist?.toString(),
            isPlaying = player.isPlaying,
            artwork = bitmap,
        )
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaLibrarySession? = mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        if (::player.isInitialized) {
            queuePersistenceManager.flushBlocking(player)
        }
        serviceScope.cancel()
        PlayerManager.unregisterPlaybackService()
        try {
            loudnessEnhancer?.release()
            loudnessEnhancer = null
        } catch (_: Exception) {
        }
        mediaLibrarySession?.run {
            if (currentAudioSessionId > 0) {
                sendBroadcast(
                    Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, currentAudioSessionId)
                        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    }
                )
            }
            player.release()
            ExoCache.getInstance(applicationContext).release()
            release()
            mediaLibrarySession = null
        }
        super.onDestroy()
    }

    private fun skipToNextAvailableItem() {
        Toast.makeText(
            applicationContext,
            getString(R.string.song_unavailable_message), Toast.LENGTH_SHORT
        ).show()

        val itemCount = player.mediaItemCount
        if (itemCount == 0) {
            return
        }

        val startIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val wrapAround = player.repeatMode == Player.REPEAT_MODE_ALL
        var index = startIndex

        repeat(itemCount) {
            index += 1
            if (index >= itemCount) {
                if (!wrapAround) {
                    player.stop()
                    return
                }
                index = 0
            }

            if (player.getMediaItemAt(index).isAvailable) {
                player.seekTo(index, C.TIME_UNSET)
                player.prepare()
                return
            }

        }

        player.stop()
    }

    private fun updateCurrentMediaItemThumbnail(mediaItem: MediaItem?) {
        if (mediaItem == null) {
            return
        }

        val context = applicationContext
        val songId = mediaItem.mediaId

        serviceScope.launch {
            try {
                val imageDir = UmihiHelper.getDownloadDirectory(
                    context,
                    Constants.Downloads.THUMBNAILS_FOLDER
                )

                val downloadedImage = File(imageDir, "$songId.jpg")
                if (downloadedImage.exists()) {
                    val imageBytes = downloadedImage.readBytes()

                    updateMediaItemArtwork(
                        mediaItem,
                        imageBytes.cappedTo(),
                        downloadedImage.toUri()
                    )
                    return@launch
                }

                songRepository.getSongInfo(songId)
                    .collect { result ->
                        when (result) {
                            is ApiResult.Success -> {
                                val song = result.data
                                val thumbnail = song.thumbnailHref
                                if (thumbnail.isNotBlank()) {
                                    val artBytes = UmihiHelper.fetchArtworkBytes(thumbnail)
                                    if (artBytes != null) {
                                        updateMediaItemArtwork(
                                            mediaItem,
                                            artBytes,
                                            song.thumbnailHref.toUri()
                                        )
                                    }
                                    return@collect
                                }
                            }

                            is ApiResult.Error -> {
                                error("Request to YouTube failed")
                            }

                            else -> {}
                        }
                    }
            } catch (ex: Exception) {
                printe(
                    message = "Failed to get full res thumbnail for $songId. Error : ${ex.message}",
                )
            }
        }
    }

    private suspend fun updateMediaItemArtwork(
        mediaItem: MediaItem,
        artBytes: ByteArray?,
        uri: Uri
    ) {
        val extras = mediaItem.mediaMetadata.extras
        extras?.putString(
            Constants.ExoPlayer.SongMetadata.UID,
            Uuid.random().toString()
        )

        val updated = mediaItem.buildUpon()
            .setMediaMetadata(
                mediaItem.mediaMetadata.buildUpon()
                    .setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .setArtworkUri(uri)
                    .setExtras(extras)
                    .build()
            )
            .build()

        withContext(Dispatchers.Main) {
            if (player.currentMediaItem?.mediaId == mediaItem.mediaId) {
                player.replaceMediaItem(
                    player.currentMediaItemIndex,
                    updated
                )
                updateWidgetFromPlayer(artBytes)
            }
        }
    }

    companion object {
        private val RECOVERABLE_ERROR_CODES = setOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        )
    }
}

@OptIn(UnstableApi::class)
private class AlwaysAvailableSkipCommandsPlayer(player: Player) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands {
        return super.getAvailableCommands().buildUpon()
            .add(COMMAND_SEEK_TO_NEXT)
            .add(COMMAND_SEEK_TO_PREVIOUS)
            .build()
    }
}