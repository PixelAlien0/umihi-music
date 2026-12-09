package ca.ilianokokoro.umihi.music.data.datasources.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import ca.ilianokokoro.umihi.music.models.CachedLyrics

@Dao
interface CachedLyricsDao {
    @Query("SELECT * FROM cached_lyrics WHERE youtubeId = :youtubeId")
    suspend fun getBySongId(youtubeId: String): CachedLyrics?

    @Upsert
    suspend fun upsert(lyrics: CachedLyrics)

    @Query("UPDATE cached_lyrics SET offsetMs = :offsetMs WHERE youtubeId = :youtubeId")
    suspend fun updateOffset(youtubeId: String, offsetMs: Long)

    @Query("DELETE FROM cached_lyrics")
    suspend fun deleteAll()
}
