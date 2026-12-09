package ca.ilianokokoro.umihi.music.models

import android.net.Uri
import androidx.compose.runtime.Immutable
import ca.ilianokokoro.umihi.music.BuildConfig
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.UpdateChannel
import ca.ilianokokoro.umihi.music.models.enums.AudioQuality
import ca.ilianokokoro.umihi.music.models.enums.PlaylistDisplay
import ca.ilianokokoro.umihi.music.models.enums.ThemeMode

@Immutable
data class UmihiSettings(
    val updateChannel: UpdateChannel,
    val updateChecking: Boolean,
    val cookies: Cookies,
    val dataSyncId: String?,
    val useSpecialLanguage: Boolean,
    val useAudioOffload: Boolean,
    val keepScreenOn: Boolean,
    val sendPlaybackData: Boolean,
    val downloadOnMetered: Boolean,
    val offlineMode: Boolean,
    val exoPlayerCacheSizeMB: Int,
    val thumbnailCacheSizeMB: Int,
    val appVolume: Int,
    val themeMode: ThemeMode,
    val downloadLocation: Uri?,
    val playlistDisplay: PlaylistDisplay,
    val audioQuality: AudioQuality = AudioQuality.AUTO,
    val skipSilence: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val repeatMode: Int = 0,
    val autoSyncDownloads: Boolean = true,
) {
    val canTrack: Boolean get() = sendPlaybackData && !cookies.isEmpty()

    companion object {
        fun default(): UmihiSettings = UmihiSettings(
            updateChannel = if (BuildConfig.IS_BETA) UpdateChannel.Beta else UpdateChannel.Stable,
            updateChecking = true,
            cookies = Cookies(),
            dataSyncId = null,
            useSpecialLanguage = false,
            useAudioOffload = false,
            keepScreenOn = false,
            sendPlaybackData = false,
            downloadOnMetered = false,
            offlineMode = false,
            exoPlayerCacheSizeMB = Constants.Cache.Audio.DEFAULT_SIZE_MB,
            thumbnailCacheSizeMB = Constants.Cache.Thumbnail.DEFAULT_SIZE_MB,
            appVolume = Constants.Player.Volume.DEFAULT_PERCENT,
            themeMode = ThemeMode.SYSTEM,
            downloadLocation = null,
            playlistDisplay = PlaylistDisplay.CARD,
            audioQuality = AudioQuality.AUTO,
            skipSilence = false,
            playbackSpeed = 1.0f,
            playbackPitch = 1.0f,
            repeatMode = 0,
            autoSyncDownloads = true,
        )
    }
}

