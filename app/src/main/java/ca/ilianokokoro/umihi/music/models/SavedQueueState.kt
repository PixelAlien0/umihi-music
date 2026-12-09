package ca.ilianokokoro.umihi.music.models

import kotlinx.serialization.Serializable

@Serializable
data class SavedQueueState(
    val songs: List<Song> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val repeatMode: Int = 0,
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f,
)
