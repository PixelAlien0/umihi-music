package ca.ilianokokoro.umihi.music.models

import androidx.room.Entity
import androidx.room.PrimaryKey
import ca.ilianokokoro.umihi.music.core.Constants
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = Constants.Database.HISTORY_TABLE)
data class PlaybackHistoryEntry(
    @PrimaryKey
    val youtubeId: String,
    val title: String,
    val artists: String,
    val duration: String,
    val thumbnailHref: String,
    val isExplicit: Boolean = false,
    val playedAt: Long,
) {
    fun toSong(): Song = Song(
        youtubeId = youtubeId,
        title = title,
        artists = artists,
        duration = duration,
        thumbnailHref = thumbnailHref,
        isExplicit = isExplicit,
    )

    companion object {
        fun fromSong(song: Song, playedAt: Long = System.currentTimeMillis()): PlaybackHistoryEntry =
            PlaybackHistoryEntry(
                youtubeId = song.youtubeId,
                title = song.title,
                artists = song.artists,
                duration = song.duration,
                thumbnailHref = song.thumbnailHref,
                isExplicit = song.isExplicit,
                playedAt = playedAt,
            )
    }
}
