package ca.ilianokokoro.umihi.music.data.repositories

import ca.ilianokokoro.umihi.music.data.datasources.local.CachedLyricsDao
import ca.ilianokokoro.umihi.music.models.CachedLyrics
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.lyrics.Lyrics
import ca.ilianokokoro.umihi.music.models.lyrics.LyricsQuery
import ca.ilianokokoro.umihi.music.models.lyrics.SyncedLine
import ca.ilianokokoro.umihi.music.models.lyrics.providers.BetterLyricsProvider
import ca.ilianokokoro.umihi.music.models.lyrics.providers.LrcLibProvider
import ca.ilianokokoro.umihi.music.models.lyrics.providers.YoutubeMusicLyricsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class LyricsRepository(
    private val cachedLyricsDao: CachedLyricsDao? = null,
    private val datastoreRepository: DatastoreRepository? = null,
) {

    suspend fun getLyrics(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        cachedLyricsDao?.getBySongId(song.youtubeId)?.let { cached ->
            val lines = runCatching {
                json.decodeFromString<List<SyncedLine>>(cached.syncedLinesJson)
            }.getOrDefault(emptyList())
            if (lines.isNotEmpty() || !cached.unsyncedLyrics.isNullOrBlank()) {
                return@withContext Lyrics(
                    lines = lines,
                    unsyncedLyrics = cached.unsyncedLyrics,
                    offsetMs = cached.offsetMs,
                )
            }
        }

        if (datastoreRepository?.getSettings()?.offlineMode == true) {
            return@withContext null
        }

        val query = LyricsQuery.fromSong(song)
        for (provider in ORDER) {
            val lyrics = provider.getLyrics(query)
            if (lyrics != null) {
                cachedLyricsDao?.upsert(
                    CachedLyrics(
                        youtubeId = song.youtubeId,
                        syncedLinesJson = json.encodeToString(lyrics.lines),
                        unsyncedLyrics = lyrics.unsyncedLyrics,
                        offsetMs = lyrics.offsetMs,
                        updatedAt = System.currentTimeMillis(),
                    )
                )
                return@withContext lyrics
            }
        }
        null
    }

    suspend fun updateOffset(songId: String, offsetMs: Long) = withContext(Dispatchers.IO) {
        cachedLyricsDao?.updateOffset(songId, offsetMs)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val ORDER = listOf(
            LrcLibProvider(),
            BetterLyricsProvider(),
            YoutubeMusicLyricsProvider(),
        )
    }
}
