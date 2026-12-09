package ca.ilianokokoro.umihi.music.models.lyrics

class Lyrics(
    val lines: List<SyncedLine>,
    val unsyncedLyrics: String?,
    val offsetMs: Long = 0L,
) {

    val hasSynced
        get() = lines.isNotEmpty()

    val displayLines = lines.map {
        var cleaned = it.copy(text = it.text.trim())
        if (cleaned.text.isBlank()) {
            cleaned = it.copy(text = "…")
        }

        return@map cleaned
    }

    fun toPlainText(): String =
        if (hasSynced) {
            displayLines.joinToString("\n") { it.text }
        } else {
            unsyncedLyrics.orEmpty()
        }

    fun indexOfCurrentLine(positionMs: Long): Int {
        val adjustedPositionMs = (positionMs + offsetMs).coerceAtLeast(0L)
        var lo = 0
        var hi = lines.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (this.lines[mid].timeMs <= adjustedPositionMs) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }

}
