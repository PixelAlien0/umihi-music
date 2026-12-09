package ca.ilianokokoro.umihi.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.data.datasources.local.PlaybackHistoryDao
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import ca.ilianokokoro.umihi.music.extensions.toSong
import ca.ilianokokoro.umihi.music.models.PlaybackHistoryEntry
import ca.ilianokokoro.umihi.music.models.SavedQueueState
import ca.ilianokokoro.umihi.music.models.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

@OptIn(UnstableApi::class)
class QueuePersistenceManager(
    private val scope: CoroutineScope,
    private val datastoreRepository: DatastoreRepository,
    private val playbackHistoryDao: PlaybackHistoryDao,
) {
    private var saveQueueJob: Job? = null

    fun scheduleSave(player: Player) {
        saveQueueJob?.cancel()
        saveQueueJob = scope.launch {
            try {
                delay(500.milliseconds)
                val snapshot = withContext(Dispatchers.Main) {
                    captureQueueState(player)
                }
                if (snapshot != null) {
                    runCatching { datastoreRepository.saveQueueState(snapshot) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                printe(message = "Failed to schedule queue save: ${e.message}", exception = e)
            }
        }
    }

    fun recordHistory(song: Song) {
        val historyEntry = PlaybackHistoryEntry.fromSong(song)
        if (historyEntry.title.isBlank()) {
            return
        }
        scope.launch {
            runCatching {
                playbackHistoryDao.upsert(historyEntry)
            }
        }
    }

    fun restore(
        player: ExoPlayer,
        onSpeedPitchRestored: (Float, Float) -> Unit,
        onVolumeRestored: (Int) -> Unit,
    ) {
        scope.launch {
            try {
                val settings = datastoreRepository.getSettings()
                val savedQueue = datastoreRepository.getSavedQueueState()
                val (safeSpeed, safePitch) = sanitizePlaybackParams(
                    speed = settings.playbackSpeed,
                    pitch = settings.playbackPitch,
                )
                val safeRepeatMode = sanitizeRepeatMode(settings.repeatMode)
                withContext(Dispatchers.Main) {
                    onVolumeRestored(settings.appVolume)
                    player.skipSilenceEnabled = settings.skipSilence
                    player.repeatMode = safeRepeatMode
                    player.setPlaybackParameters(PlaybackParameters(safeSpeed, safePitch))
                    onSpeedPitchRestored(safeSpeed, safePitch)
                    if (player.mediaItemCount == 0 && savedQueue != null && savedQueue.songs.isNotEmpty()) {
                        val (queueSpeed, queuePitch) = sanitizePlaybackParams(
                            speed = savedQueue.speed,
                            pitch = savedQueue.pitch,
                        )
                        player.setMediaItems(
                            savedQueue.songs.map { it.mediaItem },
                            savedQueue.currentIndex.coerceIn(0, savedQueue.songs.lastIndex),
                            savedQueue.positionMs.coerceAtLeast(0L)
                        )
                        player.repeatMode = sanitizeRepeatMode(savedQueue.repeatMode)
                        player.setPlaybackParameters(PlaybackParameters(queueSpeed, queuePitch))
                        onSpeedPitchRestored(queueSpeed, queuePitch)
                        player.prepare()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                printe(message = "Failed to restore queue state: ${e.message}", exception = e)
            }
        }
    }

    fun flushBlocking(player: Player) {
        saveQueueJob?.cancel()
        val finalSnapshot = captureQueueState(player) ?: return
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(1000.milliseconds) {
                runCatching { datastoreRepository.saveQueueState(finalSnapshot) }
            }
        }
    }

    private fun captureQueueState(player: Player): SavedQueueState? {
        if (player.mediaItemCount == 0) {
            return null
        }
        val songs = (0 until player.mediaItemCount).map { idx ->
            player.getMediaItemAt(idx).toSong()
        }
        return SavedQueueState(
            songs = songs,
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            repeatMode = player.repeatMode,
            speed = player.playbackParameters.speed,
            pitch = player.playbackParameters.pitch,
        )
    }

    companion object {
        fun sanitizePlaybackParams(speed: Float, pitch: Float): Pair<Float, Float> {
            val safeSpeed = if (speed.isFinite()) speed.coerceIn(0.25f, 2.0f) else 1.0f
            val safePitch = if (pitch.isFinite()) pitch.coerceIn(0.5f, 2.0f) else 1.0f
            return safeSpeed to safePitch
        }

        fun sanitizeRepeatMode(mode: Int): Int {
            return when (mode) {
                Player.REPEAT_MODE_OFF,
                Player.REPEAT_MODE_ONE,
                Player.REPEAT_MODE_ALL -> mode
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
}
