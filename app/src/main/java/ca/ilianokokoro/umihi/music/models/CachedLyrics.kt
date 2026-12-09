package ca.ilianokokoro.umihi.music.models

import androidx.room.Entity
import androidx.room.PrimaryKey
import ca.ilianokokoro.umihi.music.core.Constants

@Entity(tableName = Constants.Database.LYRICS_TABLE)
data class CachedLyrics(
    @PrimaryKey
    val youtubeId: String,
    val syncedLinesJson: String,
    val unsyncedLyrics: String?,
    val offsetMs: Long = 0L,
    val updatedAt: Long,
)
