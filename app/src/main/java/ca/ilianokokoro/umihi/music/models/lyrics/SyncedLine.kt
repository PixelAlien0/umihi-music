package ca.ilianokokoro.umihi.music.models.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class SyncedLine(val timeMs: Long, val text: String)