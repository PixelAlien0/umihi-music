package ca.ilianokokoro.umihi.music.data.datasources.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import ca.ilianokokoro.umihi.music.models.PlaybackHistoryEntry

@Dao
interface PlaybackHistoryDao {
    @Upsert
    suspend fun upsert(entry: PlaybackHistoryEntry)

    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 50): List<PlaybackHistoryEntry>

    @Query("SELECT COUNT(*) FROM playback_history")
    suspend fun count(): Int

    @Query("DELETE FROM playback_history")
    suspend fun clearAll()
}
