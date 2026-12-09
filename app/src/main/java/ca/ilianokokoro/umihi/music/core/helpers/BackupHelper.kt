package ca.ilianokokoro.umihi.music.core.helpers

import android.content.Context
import android.net.Uri
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys
import ca.ilianokokoro.umihi.music.models.PlaybackHistoryEntry
import ca.ilianokokoro.umihi.music.models.Playlist
import ca.ilianokokoro.umihi.music.models.SearchHistoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class UmihiBackupSettings(
    val themeMode: String,
    val audioQuality: String,
    val skipSilence: Boolean,
    val useAudioOffload: Boolean,
    val keepScreenOn: Boolean,
    val sendPlaybackData: Boolean,
    val downloadOnMetered: Boolean,
    val offlineMode: Boolean,
    val autoSyncDownloads: Boolean,
    val exoPlayerCacheSizeMB: Int,
    val thumbnailCacheSizeMB: Int,
    val appVolume: Int,
    val playlistDisplay: String,
)

@Serializable
data class UmihiBackup(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: UmihiBackupSettings,
    val localPlaylists: List<Playlist> = emptyList(),
    val playbackHistory: List<PlaybackHistoryEntry> = emptyList(),
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
)

object BackupHelper {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    fun encodeBackup(backup: UmihiBackup): String = json.encodeToString(backup)

    fun decodeBackup(raw: String): UmihiBackup = json.decodeFromString(raw)

    suspend fun exportBackup(context: Context, uri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val container = context.appContainer
                val datastore = container.datastoreRepository
                val current = datastore.getSettings()
                val db = container.database

                val backup = UmihiBackup(
                    settings = UmihiBackupSettings(
                        themeMode = current.themeMode.name,
                        audioQuality = current.audioQuality.name,
                        skipSilence = current.skipSilence,
                        useAudioOffload = current.useAudioOffload,
                        keepScreenOn = current.keepScreenOn,
                        sendPlaybackData = current.sendPlaybackData,
                        downloadOnMetered = current.downloadOnMetered,
                        offlineMode = current.offlineMode,
                        autoSyncDownloads = current.autoSyncDownloads,
                        exoPlayerCacheSizeMB = current.exoPlayerCacheSizeMB,
                        thumbnailCacheSizeMB = current.thumbnailCacheSizeMB,
                        appVolume = current.appVolume,
                        playlistDisplay = current.playlistDisplay.name,
                    ),
                    localPlaylists = db.playlistRepository().fetchLocalPlaylists(),
                    playbackHistory = db.playbackHistoryDao().getRecent(200),
                    searchHistory = db.searchHistoryDao().getRecent(100),
                )

                val encoded = encodeBackup(backup)
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(encoded.toByteArray(Charsets.UTF_8))
                } ?: error("Failed to open output stream")
                Unit
            }
        }

    suspend fun importBackup(context: Context, uri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                } ?: error("Failed to open input stream")

                val backup = decodeBackup(raw)
                val container = context.appContainer
                val datastore = container.datastoreRepository
                val s = backup.settings
                datastore.save(PreferenceKeys.THEME_MODE, s.themeMode)
                datastore.save(PreferenceKeys.AUDIO_QUALITY, s.audioQuality)
                datastore.save(PreferenceKeys.SKIP_SILENCE, s.skipSilence)
                datastore.save(PreferenceKeys.USE_AUDIO_OFFLOAD, s.useAudioOffload)
                datastore.save(PreferenceKeys.KEEP_SCREEN_ON, s.keepScreenOn)
                datastore.save(PreferenceKeys.SEND_PLAYBACK_DATA, s.sendPlaybackData)
                datastore.save(PreferenceKeys.DOWNLOAD_ON_METERED, s.downloadOnMetered)
                datastore.save(PreferenceKeys.OFFLINE_MODE, s.offlineMode)
                datastore.save(PreferenceKeys.AUTO_SYNC_DOWNLOADS, s.autoSyncDownloads)
                datastore.save(PreferenceKeys.EXOPLAYER_CACHE_SIZE, s.exoPlayerCacheSizeMB)
                datastore.save(PreferenceKeys.THUMBNAIL_CACHE_SIZE, s.thumbnailCacheSizeMB)
                datastore.save(PreferenceKeys.APP_VOLUME, s.appVolume)
                datastore.save(PreferenceKeys.PLAYLIST_DISPLAY, s.playlistDisplay)

                val db = container.database
                val playlistDao = db.playlistRepository()
                backup.localPlaylists.forEach { playlist ->
                    playlistDao.insertPlaylistWithSongs(playlist)
                }
                val historyDao = db.playbackHistoryDao()
                backup.playbackHistory.forEach { entry ->
                    historyDao.upsert(entry)
                }
                val searchHistoryDao = db.searchHistoryDao()
                backup.searchHistory.forEach { entry ->
                    searchHistoryDao.upsert(entry)
                }
            }
        }
}
