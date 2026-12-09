package ca.ilianokokoro.umihi.music.core.workers

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.DownloadHelper
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.core.managers.NotificationManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.coroutines.cancellation.CancellationException

class PlaylistDownloadWorker(
    private val appContext: Context,
    private val params: WorkerParameters
) :
    CoroutineWorker(appContext, params) {

    private val container = appContext.appContainer
    private val playlistRepository = container.database.playlistRepository()
    private val localSongRepository = container.database.songRepository()
    private val songRepository = container.songRepository

    private val progressUpdate = Mutex()

    @OptIn(ExperimentalAtomicApi::class)
    override suspend fun doWork(): Result {
        val playlistId = params.inputData.getString(PLAYLIST_KEY)
            ?: return Result.failure()

        val playlist = playlistRepository.getPlaylistById(playlistId)
            ?: return Result.failure()

        printd(
            message = "Starting playlist download for $playlistId",
        )

        return try {
            val songsToDownload = playlist.songs.filter { song -> song.isAvailable && !song.downloaded }
            if (songsToDownload.isEmpty()) {
                refreshDownloadState(playlistId)
                return Result.success()
            }

            val totalSongs = songsToDownload.size
            val processedSongs = AtomicInt(0)
            val failedSongs = AtomicInt(0)

            val (notificationId, notification) =
                NotificationManager.createPlaylistDownloadProgressNotification(
                    appContext, playlist, 0, totalSongs
                )
            val foregroundInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(
                    notificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                ForegroundInfo(notificationId, notification)
            }
            runCatching { setForeground(foregroundInfo) }.onFailure {
                printe(
                    message = "Failed to promote PlaylistDownloadWorker to foreground",
                    exception = it as? Exception
                )
            }

            NotificationManager.showPlaylistDownloadProgress(
                appContext,
                playlist,
                0,
                totalSongs
            )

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

            val semaphore = Semaphore(Constants.Downloads.MAX_CONCURRENT_DOWNLOADS)
            coroutineScope {
                songsToDownload.map { song ->
                    async {
                        semaphore.withPermit {
                            try {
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
                            } catch (e: CancellationException) {
                                printd("Song download canceled ${song.title}")
                                throw e
                            } catch (e: Exception) {
                                failedSongs.incrementAndFetch()
                                NotificationManager.showSongDownloadFailed(appContext, song)
                                printe(
                                    message = "Error downloading song: ${song.title}",
                                    exception = e
                                )
                            } finally {
                                progressUpdate.withLock {
                                    val processed = processedSongs.incrementAndFetch()
                                    NotificationManager.showPlaylistDownloadProgress(
                                        appContext, playlist, processed, totalSongs
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            val failed = failedSongs.load()
            when {
                failed == 0 ->
                    NotificationManager.showPlaylistDownloadSuccess(appContext, playlist)

                failed >= totalSongs ->
                    NotificationManager.showPlaylistDownloadFailure(appContext, playlist)

                else -> NotificationManager.showPlaylistDownloadPartial(
                    appContext, playlist, totalSongs - failed, totalSongs
                )
            }
            printd("Playlist download complete ($failed/$totalSongs failed)")
            refreshDownloadState(playlistId)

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

            withContext(NonCancellable) {
                refreshDownloadState(playlistId)
            }

            if (isUserCancelled) {
                NotificationManager.showPlaylistDownloadCanceled(appContext, playlist)
                printd("Playlist download canceled ${playlist.info.title}")
                Result.failure()
            } else {
                printd("Playlist download interrupted, retrying ${playlist.info.title}")
                Result.retry()
            }
        } catch (e: Exception) {
            NotificationManager.showPlaylistDownloadFailure(appContext, playlist)
            printe(message = e.toString(), exception = e)
            refreshDownloadState(playlistId)
            Result.failure()
        }
    }

    private suspend fun refreshDownloadState(playlistId: String) {
        try {
            val playlist = playlistRepository.getPlaylistById(playlistId) ?: return
            val downloadState = playlist.downloadState
            if (playlist.info.downloadState == downloadState) {
                return
            }
            playlistRepository.updateDownloadState(playlistId, downloadState)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            printe(message = "Failed to refresh download state of $playlistId", exception = e)
        }
    }


    companion object {
        const val PLAYLIST_KEY = "playlist"
    }
}