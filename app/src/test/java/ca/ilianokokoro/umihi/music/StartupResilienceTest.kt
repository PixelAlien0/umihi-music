package ca.ilianokokoro.umihi.music

import androidx.media3.common.Player
import ca.ilianokokoro.umihi.music.audio.QueuePersistenceManager
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class StartupResilienceTest {

    @Test
    fun parseUpdateChannel_handlesValidUnknownAndNullValues() {
        assertEquals(
            DatastoreRepository.UpdateChannel.Stable,
            DatastoreRepository.parseUpdateChannel("Stable", isBetaBuild = true)
        )
        assertEquals(
            DatastoreRepository.UpdateChannel.Beta,
            DatastoreRepository.parseUpdateChannel("Beta", isBetaBuild = false)
        )
        assertEquals(
            DatastoreRepository.UpdateChannel.Beta,
            DatastoreRepository.parseUpdateChannel("corrupted_value", isBetaBuild = true)
        )
        assertEquals(
            DatastoreRepository.UpdateChannel.Stable,
            DatastoreRepository.parseUpdateChannel("corrupted_value", isBetaBuild = false)
        )
        assertEquals(
            DatastoreRepository.UpdateChannel.Beta,
            DatastoreRepository.parseUpdateChannel(null, isBetaBuild = true)
        )
        assertEquals(
            DatastoreRepository.UpdateChannel.Stable,
            DatastoreRepository.parseUpdateChannel(null, isBetaBuild = false)
        )
    }

    @Test
    fun sanitizePlaybackParams_clampsOutOfRangeAndNonFiniteValues() {
        assertEquals(1.25f to 0.75f, QueuePersistenceManager.sanitizePlaybackParams(1.25f, 0.75f))
        assertEquals(0.25f to 0.5f, QueuePersistenceManager.sanitizePlaybackParams(0f, -1f))
        assertEquals(2.0f to 2.0f, QueuePersistenceManager.sanitizePlaybackParams(5.0f, 9.0f))
        assertEquals(
            1.0f to 1.0f,
            QueuePersistenceManager.sanitizePlaybackParams(Float.NaN, Float.POSITIVE_INFINITY)
        )
        assertEquals(
            1.0f to 1.0f,
            QueuePersistenceManager.sanitizePlaybackParams(Float.NEGATIVE_INFINITY, Float.NaN)
        )
    }

    @Test
    fun sanitizeRepeatMode_mapsInvalidModesToOff() {
        assertEquals(Player.REPEAT_MODE_OFF, QueuePersistenceManager.sanitizeRepeatMode(Player.REPEAT_MODE_OFF))
        assertEquals(Player.REPEAT_MODE_ONE, QueuePersistenceManager.sanitizeRepeatMode(Player.REPEAT_MODE_ONE))
        assertEquals(Player.REPEAT_MODE_ALL, QueuePersistenceManager.sanitizeRepeatMode(Player.REPEAT_MODE_ALL))
        assertEquals(Player.REPEAT_MODE_OFF, QueuePersistenceManager.sanitizeRepeatMode(-1))
        assertEquals(Player.REPEAT_MODE_OFF, QueuePersistenceManager.sanitizeRepeatMode(99))
    }
}
