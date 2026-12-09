package ca.ilianokokoro.umihi.music.core.managers

import android.content.Context
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.session.MediaController
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper
import ca.ilianokokoro.umihi.music.models.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MixQueueManager(
    private val scope: CoroutineScope,
    private val controllerProvider: () -> MediaController?,
    private val contextProvider: () -> Context?,
    private val currentSongProvider: () -> Song?,
) {
    private val _isMixActive = MutableStateFlow(false)
    val isMixActive: StateFlow<Boolean> = _isMixActive.asStateFlow()

    private val _isMixLoading = MutableStateFlow(false)
    val isMixLoading: StateFlow<Boolean> = _isMixLoading.asStateFlow()

    private var mixContinuationToken: String? = null

    fun toggleMix() {
        if (_isMixActive.value) {
            disable()
            return
        }

        val currentSong = currentSongProvider() ?: return
        startMix(videoId = currentSong.youtubeId, replaceQueue = false)
    }

    fun playMix(song: Song) {
        startMix(videoId = song.youtubeId, seedSong = song, replaceQueue = true)
    }

    fun playPlaylistMix(playlistId: String) {
        startMix(playlistId = playlistId, replaceQueue = true)
    }

    fun disable() {
        _isMixActive.value = false
        mixContinuationToken = null
    }

    fun reset() {
        _isMixLoading.value = false
        disable()
    }

    fun maybeLoadMore() {
        if (!_isMixActive.value || _isMixLoading.value) {
            return
        }

        val continuation = mixContinuationToken ?: return
        val controller = controllerProvider() ?: return
        if (controller.mediaItemCount == 0) {
            return
        }

        val index = controller.currentMediaItemIndex
        if (index < 0) {
            return
        }

        val remaining = controller.mediaItemCount - 1 - index
        if (remaining <= Constants.Player.MIX_LOAD_MORE_THRESHOLD) {
            loadMoreMix(continuation)
        }
    }

    private fun startMix(
        videoId: String? = null,
        playlistId: String? = null,
        seedSong: Song? = null,
        replaceQueue: Boolean,
    ) {
        if (_isMixLoading.value) {
            return
        }

        if (videoId == null && playlistId == null) {
            return
        }

        _isMixLoading.value = true

        scope.launch {
            try {
                val context = contextProvider() ?: return@launch
                val container = context.appContainer
                val settings = container.datastoreRepository.getSettings()
                check(!settings.offlineMode)

                val page = container.songDataSource.getMix(
                    settings = settings,
                    videoId = videoId,
                    playlistId = playlistId
                )
                check(page.songs.isNotEmpty())

                withContext(Dispatchers.Main.immediate) {
                    val controller = controllerProvider() ?: return@withContext

                    val mixItems = page.songs.asSequence()
                        .filterNot { it.youtubeId == videoId }
                        .distinctBy { it.youtubeId }
                        .map { it.mediaItem }
                        .toList()

                    if (replaceQueue) {
                        val resumePositionMs = if (
                            seedSong != null &&
                            seedSong.youtubeId == controller.currentMediaItem?.mediaId
                        ) {
                            controller.currentPosition
                        } else {
                            C.TIME_UNSET
                        }

                        controller.setMediaItems(
                            listOfNotNull(seedSong?.mediaItem) + mixItems,
                            0,
                            resumePositionMs
                        )
                        controller.prepare()
                        controller.play()
                    } else {
                        val queuedIds = (0 until controller.mediaItemCount)
                            .mapNotNull { controller.getMediaItemAt(it).mediaId }
                            .toHashSet()

                        val newItems = mixItems.filterNot { it.mediaId in queuedIds }
                        if (newItems.isNotEmpty()) {
                            controller.addMediaItems(controller.mediaItemCount, newItems)
                        }
                    }

                    mixContinuationToken = page.continuation
                    _isMixActive.value = true

                    Toast.makeText(context, R.string.mix_started_toast, Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogHelper.printe(e.toString())
                withContext(Dispatchers.Main.immediate) {
                    contextProvider()?.let { context ->
                        Toast.makeText(context, R.string.mix_failed, Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                _isMixLoading.value = false
            }

            withContext(Dispatchers.Main.immediate) {
                maybeLoadMore()
            }
        }
    }

    private fun loadMoreMix(continuation: String) {
        _isMixLoading.value = true

        scope.launch {
            try {
                val context = contextProvider() ?: return@launch
                val container = context.appContainer
                val settings = container.datastoreRepository.getSettings()
                if (settings.offlineMode) {
                    return@launch
                }

                val page = container.songDataSource.getMixContinuation(continuation, settings)

                withContext(Dispatchers.Main.immediate) {
                    if (!_isMixActive.value || mixContinuationToken != continuation) {
                        return@withContext
                    }

                    mixContinuationToken = page.continuation

                    val controller = controllerProvider() ?: return@withContext
                    val existingIds = (0 until controller.mediaItemCount)
                        .mapNotNull { controller.getMediaItemAt(it).mediaId }
                        .toHashSet()

                    val mixItems = page.songs.asSequence()
                        .filterNot { it.youtubeId in existingIds }
                        .distinctBy { it.youtubeId }
                        .map { it.mediaItem }
                        .toList()

                    if (mixItems.isNotEmpty()) {
                        controller.addMediaItems(controller.mediaItemCount, mixItems)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                _isMixLoading.value = false
            }
        }
    }
}
