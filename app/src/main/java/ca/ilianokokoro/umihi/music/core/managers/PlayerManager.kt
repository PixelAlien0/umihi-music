package ca.ilianokokoro.umihi.music.core.managers

import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.audio.PlaybackService
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import ca.ilianokokoro.umihi.music.extensions.toSong
import ca.ilianokokoro.umihi.music.models.PlaybackAudioInfo
import ca.ilianokokoro.umihi.music.models.Playlist
import ca.ilianokokoro.umihi.music.models.Song
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

object PlayerManager {
    @Volatile
    private var controllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var controller: MediaController? = null

    private val _controllerState = MutableStateFlow<MediaController?>(null)
    val controllerState: StateFlow<MediaController?> = _controllerState.asStateFlow()

    private val _currentSongId = MutableStateFlow<String?>(null)
    val currentSongId: StateFlow<String?> = _currentSongId.asStateFlow()

    private val _playerOpenRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val playerOpenRequests: SharedFlow<Unit> = _playerOpenRequests.asSharedFlow()

    fun requestPlayerOpen() {
        _playerOpenRequests.tryEmit(Unit)
    }

    private var listenerController: MediaController? = null
    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _currentSongId.value = mediaItem?.mediaId
            maybeLoadMoreMix()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            maybeLoadMoreMix()
        }
    }

    val currentController: MediaController?
        get() = controller?.takeIf { it.isConnected }

    private val isConnected: Boolean
        get() = controller?.isConnected == true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val sleepTimerManager = SleepTimerManager(scope)
    val sleepTimerRemainingSeconds: StateFlow<Long?> = sleepTimerManager.sleepTimerRemainingSeconds

    private val mixQueueManager = MixQueueManager(
        scope = scope,
        controllerProvider = { currentController },
        contextProvider = { appContext },
        currentSongProvider = ::getCurrentSong,
    )
    val isMixActive: StateFlow<Boolean> = mixQueueManager.isMixActive
    val isMixLoading: StateFlow<Boolean> = mixQueueManager.isMixLoading

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackPitch = MutableStateFlow(1.0f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()

    private val _audioInfo = MutableStateFlow(PlaybackAudioInfo())
    val audioInfo = _audioInfo.asStateFlow()

    private var playbackService: PlaybackService? = null

    private val _appVolume = MutableStateFlow(Constants.Player.Volume.DEFAULT_PERCENT)
    val appVolume: StateFlow<Int> = _appVolume.asStateFlow()

    private var appContext: Context? = null

    fun registerPlaybackService(service: PlaybackService) {
        playbackService = service
    }

    fun unregisterPlaybackService() {
        playbackService = null
    }

    fun setInitialVolume(volume: Int) {
        _appVolume.value = volume
    }

    fun setAppVolume(volume: Int) {
        val clamped = volume.coerceIn(
            Constants.Player.Volume.MIN_PERCENT,
            Constants.Player.Volume.MAX_PERCENT
        )
        _appVolume.value = clamped
        playbackService?.applyAppVolume(clamped)

        val context = appContext ?: return

        scope.launch {
            datastore(context).save(
                DatastoreRepository.PreferenceKeys.APP_VOLUME,
                clamped
            )
        }
    }

    fun updatePlaybackInfo(info: PlaybackAudioInfo) {
        _audioInfo.value = info
    }

    @Synchronized
    fun connectController(context: Context) {
        val appContext = context.applicationContext
        this.appContext = appContext

        if (isConnected) {
            controller?.let { connectedController ->
                _controllerState.value = connectedController
                observePlayer(connectedController)
            }
            return
        }

        if (controllerFuture != null) {
            return
        }

        clearDeadController()

        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java)
        )

        val future = MediaController.Builder(appContext, sessionToken).buildAsync()
        controllerFuture = future

        future.addListener(
            {
                try {
                    val built = future.get()

                    synchronized(this@PlayerManager) {
                        controller = built
                        _controllerState.value = built
                        observePlayer(built)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    clearDeadController()
                } finally {
                    synchronized(this@PlayerManager) {
                        controllerFuture = null
                    }
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    val playbackState: Int
        get() = currentController?.playbackState ?: Player.STATE_IDLE

    val isPlaying: Boolean
        get() = currentController?.isPlaying == true

    val repeatMode: Int
        get() = currentController?.repeatMode ?: Player.REPEAT_MODE_OFF

    fun seekToIndex(index: Int, positionMs: Long = C.TIME_UNSET) {
        currentController?.seekTo(index, positionMs)
    }

    fun skipToNext() {
        currentController?.run {
            seekToNextMediaItem()
            prepare()
        }
    }

    fun skipToPrevious() {
        currentController?.run {
            seekToPreviousMediaItem()
            prepare()
        }
    }

    fun cycleRepeatMode() {
        val controller = currentController ?: return

        val nextRepeatMode = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_OFF
        }

        controller.repeatMode = nextRepeatMode
        appContext?.let { context ->
            scope.launch {
                datastore(context).save(
                    DatastoreRepository.PreferenceKeys.REPEAT_MODE,
                    nextRepeatMode
                )
            }
        }
    }

    fun playPlaylist(playlist: Playlist, index: Int = 0) {
        val controller = currentController ?: return
        val mediaItems = playlist.mediaItems

        if (mediaItems.isEmpty()) {
            return
        }

        controller.setMediaItems(
            mediaItems,
            index.coerceIn(0, mediaItems.lastIndex),
            C.TIME_UNSET
        )

        controller.prepare()
        controller.play()
    }

    fun shufflePlaylist(playlist: Playlist) {
        val shuffledPlaylist = playlist.copy(
            songs = playlist.songs.shuffled()
        )

        playPlaylist(shuffledPlaylist)
    }

    fun playQueue(
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L
    ) {
        if (mediaItems.isEmpty()) {
            return
        }

        currentController?.run {
            setMediaItems(
                mediaItems,
                startIndex.coerceIn(0, mediaItems.lastIndex),
                startPositionMs
            )
            prepare()
            play()
        }
    }

    fun playSong(song: Song) {
        val controller = currentController ?: return

        controller.setMediaItem(song.mediaItem)
        controller.prepare()
        controller.play()
    }

    fun toggleMix() = mixQueueManager.toggleMix()

    private fun disableMix() = mixQueueManager.disable()

    fun playMix(song: Song) = mixQueueManager.playMix(song)

    fun playPlaylistMix(playlistId: String) = mixQueueManager.playPlaylistMix(playlistId)

    private fun maybeLoadMoreMix() = mixQueueManager.maybeLoadMore()

    private fun toast(messageRes: Int, duration: Int) {
        val context = appContext ?: return
        Toast.makeText(context, messageRes, duration).show()
    }

    private fun datastore(context: Context): DatastoreRepository =
        context.appContainer.datastoreRepository

    private fun observePlayer(controller: MediaController) {
        if (listenerController !== controller) {
            listenerController?.removeListener(playerListener)
            listenerController = controller
            controller.addListener(playerListener)
        }
        _currentSongId.value = controller.currentMediaItem?.mediaId
    }

    suspend fun getPlaybackPosition(): Pair<Float, Float>? {
        return withContext(Dispatchers.Main.immediate) {
            val controller = currentController ?: return@withContext null
            val positionMs = controller.currentPosition
            val durationMs = controller.duration
            if (positionMs <= 0 || durationMs <= 0) {
                return@withContext null
            }
            (positionMs / 1000f) to (durationMs / 1000f)
        }
    }

    fun addNext(song: Song) {
        val controller = currentController ?: return

        val insertIndex = if (controller.mediaItemCount == 0) {
            0
        } else {
            (controller.currentMediaItemIndex + 1)
                .coerceIn(0, controller.mediaItemCount)
        }

        controller.addMediaItem(insertIndex, song.mediaItem)

        toast(R.string.play_next_toast, Toast.LENGTH_SHORT)

        playIfFirstQueueItem()
    }

    fun addToQueue(song: Song) {
        val controller = currentController ?: return

        controller.addMediaItem(controller.mediaItemCount, song.mediaItem)

        toast(R.string.added_queue_toast, Toast.LENGTH_SHORT)

        playIfFirstQueueItem()
    }

    fun removeMediaItem(index: Int) {
        val controller = currentController ?: return

        if (index in 0 until controller.mediaItemCount) {
            controller.removeMediaItem(index)
        }
    }

    fun shuffleQueue() {
        val controller = currentController ?: return

        val currentIndex = controller.currentMediaItemIndex
        if (currentIndex < 0 || controller.mediaItemCount <= 1) {
            return
        }

        if (currentIndex != 0) {
            controller.moveMediaItem(currentIndex, 0)
        }

        val trailing = (1 until controller.mediaItemCount)
            .map(controller::getMediaItemAt)

        controller.removeMediaItems(1, controller.mediaItemCount)
        controller.addMediaItems(trailing.shuffled())

        toast(R.string.shuffled_queue_toast, Toast.LENGTH_SHORT)
    }

    fun clearQueue() {
        disableMix()

        currentController?.run {
            stop()
            clearMediaItems()
        }

        appContext?.let { context ->
            scope.launch {
                datastore(context).clearSavedQueueState()
            }
        }
    }

    @Synchronized
    fun getQueue(): List<Song> {
        val controller = currentController ?: return emptyList()

        return List(controller.mediaItemCount) { index ->
            controller.getMediaItemAt(index).toSong()
        }
    }

    @Synchronized
    fun getCurrentSong(): Song? {
        return currentController?.currentMediaItem?.toSong()
    }

    @Synchronized
    fun getCurrentIndex(): Int {
        return currentController?.currentMediaItemIndex ?: C.INDEX_UNSET
    }

    @OptIn(UnstableApi::class)
    fun setAudioOffloadEnabled(value: Boolean) {
        val controller = currentController ?: return

        val mode = if (value) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }

        controller.trackSelectionParameters =
            controller.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(
                    controller.trackSelectionParameters.audioOffloadPreferences
                        .buildUpon()
                        .setAudioOffloadMode(mode)
                        .build()
                )
                .build()
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerManager.startTimer(minutes) {
            withContext(Dispatchers.Main) {
                currentController?.pause()
            }
        }
    }

    fun startSleepTimerEndOfSong() {
        val controller = currentController ?: return
        sleepTimerManager.startEndOfSong(controller)
    }

    fun setInitialPlaybackParameters(speed: Float, pitch: Float) {
        _playbackSpeed.value = speed
        _playbackPitch.value = pitch
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        playbackService?.setSkipSilenceEnabled(enabled)
    }

    fun getAudioSessionId(): Int {
        return playbackService?.getAudioSessionId() ?: C.AUDIO_SESSION_ID_UNSET
    }

    fun setPlaybackSpeed(speed: Float) {
        val pitch = _playbackPitch.value
        currentController?.setPlaybackParameters(PlaybackParameters(speed, pitch))
        _playbackSpeed.value = speed
        appContext?.let { context ->
            scope.launch {
                datastore(context).save(
                    DatastoreRepository.PreferenceKeys.PLAYBACK_SPEED,
                    speed
                )
            }
        }
    }

    fun setPlaybackPitch(pitch: Float) {
        val speed = _playbackSpeed.value
        currentController?.setPlaybackParameters(PlaybackParameters(speed, pitch))
        _playbackPitch.value = pitch
        appContext?.let { context ->
            scope.launch {
                datastore(context).save(
                    DatastoreRepository.PreferenceKeys.PLAYBACK_PITCH,
                    pitch
                )
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerManager.cancel(currentController)
    }

    private fun playIfFirstQueueItem() {
        val controller = currentController ?: return

        if (controller.mediaItemCount == 1) {
            controller.prepare()
            controller.play()
        }
    }

    @Synchronized
    private fun clearDeadController() {
        listenerController?.removeListener(playerListener)
        listenerController = null
        _currentSongId.value = null
        mixQueueManager.reset()
        controller = null
        _controllerState.value = null
    }
}
