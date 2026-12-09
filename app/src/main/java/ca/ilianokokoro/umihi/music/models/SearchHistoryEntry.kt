package ca.ilianokokoro.umihi.music.models

import androidx.room.Entity
import androidx.room.PrimaryKey
import ca.ilianokokoro.umihi.music.core.Constants
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = Constants.Database.SEARCH_HISTORY_TABLE)
data class SearchHistoryEntry(
    @PrimaryKey
    val query: String,
    val searchedAt: Long,
)
