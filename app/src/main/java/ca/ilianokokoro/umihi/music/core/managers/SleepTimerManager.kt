package ca.ilianokokoro.umihi.music.core.managers

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class SleepTimerManager(
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private var sleepTimerJob: Job? = null
    private var endOfSongListener: Player.Listener? = null

    private val _sleepTimerRemainingSeconds = MutableStateFlow<Long?>(null)
    val sleepTimerRemainingSeconds: StateFlow<Long?> = _sleepTimerRemainingSeconds.asStateFlow()

    fun startTimer(
        minutes: Int,
        onExpire: suspend () -> Unit,
    ) {
        startRemaining(minutes * 60L, onExpire)
    }

    fun startEndOfSong(
        controller: Player,
        onBeforeCancel: () -> Unit = {},
    ) {
        cancel(controller)
        onBeforeCancel()

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int
            ) {
                if (
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                ) {
                    controller.pause()
                    cancel(controller)
                }
            }
        }

        controller.addListener(listener)
        endOfSongListener = listener

        sleepTimerJob = scope.launch {
            while (isActive) {
                val remainingSeconds = withContext(Dispatchers.Main.immediate) {
                    val durationMs = controller.duration
                    val positionMs = controller.currentPosition

                    if (durationMs > 0) {
                        ((durationMs - positionMs) / 1000).coerceAtLeast(0)
                    } else {
                        -1L
                    }
                }

                _sleepTimerRemainingSeconds.value = remainingSeconds

                delay(
                    if (remainingSeconds >= 0) {
                        250.milliseconds
                    } else {
                        1.seconds
                    }
                )
            }
        }
    }

    fun cancel(controller: Player? = null) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null

        endOfSongListener?.let { listener ->
            controller?.removeListener(listener)
        }
        endOfSongListener = null
        _sleepTimerRemainingSeconds.value = null
    }

    private fun startRemaining(
        remainingSeconds: Long,
        onExpire: suspend () -> Unit,
    ) {
        cancel()

        val deadlineMs = nowMs() + remainingSeconds * 1000L

        sleepTimerJob = scope.launch {
            while (isActive) {
                val millisRemaining = (deadlineMs - nowMs()).coerceAtLeast(0L)
                val remaining = (millisRemaining + 999L) / 1000L

                _sleepTimerRemainingSeconds.value = remaining

                if (remaining <= 0L) {
                    break
                }

                delay(250.milliseconds)
            }

            _sleepTimerRemainingSeconds.value = null
            onExpire()
        }
    }
}
