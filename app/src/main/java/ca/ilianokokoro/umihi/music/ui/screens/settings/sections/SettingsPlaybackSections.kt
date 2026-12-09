package ca.ilianokokoro.umihi.music.ui.screens.settings.sections

import android.app.Application
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.managers.PlayerManager
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.models.enums.ThemeMode
import ca.ilianokokoro.umihi.music.ui.icons.brightness_auto
import ca.ilianokokoro.umihi.music.ui.icons.dark_mode
import ca.ilianokokoro.umihi.music.ui.icons.delete
import ca.ilianokokoro.umihi.music.ui.icons.history
import ca.ilianokokoro.umihi.music.ui.icons.light_mode
import ca.ilianokokoro.umihi.music.ui.icons.memory
import ca.ilianokokoro.umihi.music.ui.icons.mobile
import ca.ilianokokoro.umihi.music.ui.icons.sensors
import ca.ilianokokoro.umihi.music.ui.icons.speed
import ca.ilianokokoro.umihi.music.ui.icons.visibility
import ca.ilianokokoro.umihi.music.ui.icons.volume_up
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.BooleanSettingItem
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingSpacer
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingsItem
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingsSection

@Composable
fun GeneralSection(
    settings: UmihiSettings,
    onOpenThemeSelector: () -> Unit,
    onOpenHiddenPlaylists: () -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleSendPlaybackData: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.general)
    ) {
        SettingsItem(
            title = stringResource(R.string.theme),
            subtitle = stringResource(
                when (settings.themeMode) {
                    ThemeMode.DARK -> R.string.theme_dark
                    ThemeMode.LIGHT -> R.string.theme_light
                    ThemeMode.SYSTEM -> R.string.theme_system
                }
            ),
            leadingIcon = when (settings.themeMode) {
                ThemeMode.DARK -> dark_mode
                ThemeMode.LIGHT -> light_mode
                ThemeMode.SYSTEM -> brightness_auto
            },
            onClick = onOpenThemeSelector
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.show_hidden_playlists_title),
            subtitle = stringResource(R.string.show_hidden_playlists_description),
            leadingIcon = visibility,
            onClick = onOpenHiddenPlaylists
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.keep_screen_on_title),
            subtitle = stringResource(R.string.keep_screen_on_title_description),
            leadingIcon = mobile,
            value = settings.keepScreenOn,
            onToggle = onToggleKeepScreenOn
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.send_playback_data_title),
            subtitle = stringResource(R.string.send_playback_data_description),
            leadingIcon = history,
            value = settings.sendPlaybackData,
            onToggle = onToggleSendPlaybackData
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.clear_history),
            subtitle = stringResource(R.string.clear_history_description),
            leadingIcon = delete,
            onClick = onClearHistory
        )
    }
}

@Composable
fun PlaybackSection(
    application: Application,
    settings: UmihiSettings,
    onOpenAudioQuality: () -> Unit,
    onToggleSkipSilence: (Boolean) -> Unit,
    onToggleAudioOffload: (Boolean) -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.playback)
    ) {
        SettingsItem(
            title = stringResource(R.string.audio_quality),
            subtitle = stringResource(settings.audioQuality.labelRes),
            leadingIcon = sensors,
            onClick = onOpenAudioQuality
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.skip_silence_title),
            subtitle = stringResource(R.string.skip_silence_description),
            leadingIcon = speed,
            value = settings.skipSilence,
            onToggle = onToggleSkipSilence
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.enable_audio_offload),
            subtitle = stringResource(R.string.audio_offload_subtitle),
            leadingIcon = memory,
            value = settings.useAudioOffload,
            onToggle = onToggleAudioOffload
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.equalizer),
            subtitle = stringResource(R.string.equalizer_subtitle),
            leadingIcon = volume_up,
            onClick = {
                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, PlayerManager.getAudioSessionId())
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, application.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { application.startActivity(intent) }.onFailure {
                    Toast.makeText(
                        application,
                        application.getString(R.string.equalizer_not_found),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }
}
