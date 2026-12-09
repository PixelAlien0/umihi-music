package ca.ilianokokoro.umihi.music.ui.components.bottomsheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.speedLabel
import ca.ilianokokoro.umihi.music.ui.components.SheetHeader
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUButton
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUButtonSize
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUButtonVariant
import ca.ilianokokoro.umihi.music.ui.icons.speed
import kotlin.math.roundToInt


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedSelectorBottomSheet(
    changeVisibility: (visible: Boolean) -> Unit,
    currentSpeed: Float,
    onSelectSpeed: (speed: Float) -> Unit,
    currentPitch: Float = 1.0f,
    onSelectPitch: (pitch: Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = { changeVisibility(false) },
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(
                SheetValue.Hidden, SheetValue.Expanded
            )
        ),
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val haptic = LocalHapticFeedback.current
            val speeds = Constants.Player.SPEEDS
            val initialSpeedIndex = speeds.indexOf(currentSpeed).coerceAtLeast(0)
            val speedSliderState = rememberSliderState(
                value = initialSpeedIndex.toFloat(),
                trackRange = 0f..speeds.lastIndex.toFloat(),
                steps = speeds.size - 2,
            )

            LaunchedEffect(currentSpeed) {
                val idx = speeds.indexOf(currentSpeed).coerceAtLeast(0).toFloat()
                if (speedSliderState.value != idx) {
                    speedSliderState.value = idx
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SheetHeader(
                    icon = speed,
                    title = stringResource(R.string.playback_speed),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = speeds[speedSliderState.value.roundToInt().coerceIn(0, speeds.lastIndex)].speedLabel(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Slider(
                state = speedSliderState,
                onValueChange = { newValue ->
                    val snapped =
                        newValue.roundToInt().toFloat().coerceIn(0f, speeds.lastIndex.toFloat())
                    if (snapped != speedSliderState.value) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    speedSliderState.value = snapped
                    onSelectSpeed(speeds[snapped.roundToInt()])
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = speeds.first().speedLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = speeds.last().speedLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val pitches = Constants.Player.PITCHES
            val initialPitchIndex = pitches.indexOf(currentPitch).coerceAtLeast(0)
            val pitchSliderState = rememberSliderState(
                value = initialPitchIndex.toFloat(),
                trackRange = 0f..pitches.lastIndex.toFloat(),
                steps = pitches.size - 2,
            )

            LaunchedEffect(currentPitch) {
                val idx = pitches.indexOf(currentPitch).coerceAtLeast(0).toFloat()
                if (pitchSliderState.value != idx) {
                    pitchSliderState.value = idx
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.playback_pitch),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = pitches[pitchSliderState.value.roundToInt().coerceIn(0, pitches.lastIndex)].speedLabel(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Slider(
                state = pitchSliderState,
                onValueChange = { newValue ->
                    val snapped =
                        newValue.roundToInt().toFloat().coerceIn(0f, pitches.lastIndex.toFloat())
                    if (snapped != pitchSliderState.value) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    pitchSliderState.value = snapped
                    onSelectPitch(pitches[snapped.roundToInt()])
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pitches.first().speedLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MaterialUButton(
                    onClick = {
                        onSelectSpeed(1.0f)
                        onSelectPitch(1.0f)
                    },
                    text = stringResource(R.string.reset),
                    size = MaterialUButtonSize.Small,
                    variant = MaterialUButtonVariant.Tonal,
                    enabled = currentSpeed != 1.0f || currentPitch != 1.0f,
                )
                Text(
                    text = pitches.last().speedLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
