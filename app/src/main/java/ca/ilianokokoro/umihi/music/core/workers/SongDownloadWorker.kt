package ca.ilianokokoro.umihi.music.core.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.DownloadHelper
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.core.managers.NotificationManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

class SongDownloadWorker(
    private val appContext: Context,
    private val params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val container = appContext.appContainer
    private val playlistRepository = container.database.playlistRepository()
    private val localSongRepository = container.database.songRepository()
    private val songRepository = container.songRepository

    override suspend fun doWork(): Result {
        val playlistId = params.inputData.getString(PLAYLIST_KEY)
        val songId = params.inputData.getString(SONG_KEY)
            ?: return Result.failure()

        val song = localSongRepository.getSong(songId)
            ?: return Result.failure()

        if (!song.isAvailable) {
            printd("Song is unavailable, skipping download ${song.youtubeId}")
            return Result.success()
        }

        val playlist = playlistId?.let { playlistRepository.getPlaylistById(it) }
        if (playlistId != null && playlist == null) {
            return Result.failure()
        }

        return try {
            if (playlist != null) {
                val playlistImage = DownloadHelper.downloadImage(
                    appContext,
                    playlist.info.coverHref,
                    playlist.info.id
                )

                playlistRepository.insertPlaylist(
                    playlist.info.copy(
                        coverPath = playlistImage?.path
                    )
                )
            }

            val fullSongData = songRepository
                .getSongInfo(song.youtubeId)
                .first { it !is ApiResult.Loading }

            val fullSong = when (fullSongData) {
                is ApiResult.Success -> fullSongData.data
                is ApiResult.Error -> throw fullSongData.exception
                ApiResult.Loading -> error("Unexpected loading state")
            }

            val audioPath = DownloadHelper.downloadAudio(appContext, song)

            val thumbnailPath = DownloadHelper.downloadImage(
                appContext,
                fullSong.thumbnailHref,
                song.youtubeId
            )

            val updatedSong = song.copy(
                thumbnailPath = thumbnailPath?.path,
                audioFilePath = audioPath,
            )

            localSongRepository.create(updatedSong)

            NotificationManager.showSongDownloadSuccess(appContext, song)

            Result.success()
        } catch (_: CancellationException) {
            val isUserCancelled = withContext(NonCancellable) {
                try {
                    WorkManager.getInstance(appContext)
                        .getWorkInfoById(params.id)
                        .get()
                        ?.state == WorkInfo.State.CANCELLED
                } catch (e: Exception) {
                    false
                }
            }

            if (isUserCancelled) {
                printd("Song download canceled ${song.title}")
                Result.failure()
            } else {
                printd("Song download interrupted, retrying ${song.title}")
                Result.retry()
            }
        } catch (e: Exception) {
            NotificationManager.showSongDownloadFailed(appContext, song)

            printe(
                message = "Error downloading song: ${song.youtubeId}",
                exception = e
            )

            Result.failure()
        }
    }

    companion object {
        const val PLAYLIST_KEY = "playlist"
        const val SONG_KEY = "song"
    }
}