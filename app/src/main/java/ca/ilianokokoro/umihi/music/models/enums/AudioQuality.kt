package ca.ilianokokoro.umihi.music.models.enums

import androidx.annotation.StringRes
import ca.ilianokokoro.umihi.music.R

enum class AudioQuality(
    @param:StringRes val labelRes: Int,
    val maxBitrateBps: Int?,
) {
    AUTO(R.string.audio_quality_auto, null),
    HIGH(R.string.audio_quality_high, null),
    MEDIUM(R.string.audio_quality_medium, 128_000),
    LOW(R.string.audio_quality_low, 64_000);

    companion object {
        fun fromString(value: String?): AudioQuality =
            entries.find { it.name.equals(value, ignoreCase = true) } ?: AUTO
    }
}
