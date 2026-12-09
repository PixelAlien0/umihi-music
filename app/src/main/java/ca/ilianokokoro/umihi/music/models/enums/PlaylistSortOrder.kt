package ca.ilianokokoro.umihi.music.models.enums

import androidx.annotation.StringRes
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.models.Song

enum class PlaylistSortOrder(
    @param:StringRes val labelRes: Int,
) {
    DEFAULT(R.string.sort_default),
    TITLE_ASC(R.string.sort_title),
    ARTIST_ASC(R.string.sort_artist),
    DURATION_ASC(R.string.sort_duration_asc),
    DURATION_DESC(R.string.sort_duration_desc);

    fun sort(songs: List<Song>): List<Song> = when (this) {
        DEFAULT -> songs
        TITLE_ASC -> songs.sortedBy { it.title.lowercase() }
        ARTIST_ASC -> songs.sortedBy { it.artists.lowercase() }
        DURATION_ASC -> songs.sortedBy { it.durationSeconds ?: Int.MAX_VALUE }
        DURATION_DESC -> songs.sortedByDescending { it.durationSeconds ?: Int.MIN_VALUE }
    }
}
