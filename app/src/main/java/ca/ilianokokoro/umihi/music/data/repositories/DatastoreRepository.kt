package ca.ilianokokoro.umihi.music.data.repositories

import android.content.Context
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ca.ilianokokoro.umihi.music.BuildConfig
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.helpers.CookieCrypto
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.isNullOrInvalidId
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.APP_VOLUME
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.AUDIO_QUALITY
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.AUTO_SYNC_DOWNLOADS
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.AUTO_UPDATE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.COOKIES
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.DATA_SYNC_ID
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.DOWNLOAD_LOCATION
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.DOWNLOAD_ON_METERED
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.EXOPLAYER_CACHE_SIZE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.KEEP_SCREEN_ON
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.OFFLINE_MODE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.PLAYBACK_PITCH
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.PLAYBACK_SPEED
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.PLAYLIST_DISPLAY
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.REPEAT_MODE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.SAVED_QUEUE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.SEND_PLAYBACK_DATA
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.SKIP_SILENCE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.THEME_MODE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.THUMBNAIL_CACHE_SIZE
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.UPDATE_CHANNEL
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.USE_AUDIO_OFFLOAD
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys.USE_SPECIAL_LANGUAGE
import ca.ilianokokoro.umihi.music.models.Cookies
import ca.ilianokokoro.umihi.music.models.SavedQueueState
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.models.enums.AudioQuality
import ca.ilianokokoro.umihi.music.models.enums.PlaylistDisplay
import ca.ilianokokoro.umihi.music.models.enums.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException


val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = Constants.Datastore.NAME)

class DatastoreRepository(private val context: Context) {
    object PreferenceKeys {
        val COOKIES = stringPreferencesKey(Constants.Datastore.COOKIES_KEY)
        val DATA_SYNC_ID = stringPreferencesKey(Constants.Datastore.DATA_SYNC_ID)
        val UPDATE_CHANNEL = stringPreferencesKey(Constants.Datastore.UPDATE_CHANNEL_KEY)
        val USE_SPECIAL_LANGUAGE = booleanPreferencesKey(Constants.Datastore.USE_SPECIAL_LANGUAGE)
        val USE_AUDIO_OFFLOAD = booleanPreferencesKey(Constants.Datastore.USE_AUDIO_OFFLOAD)
        val KEEP_SCREEN_ON = booleanPreferencesKey(Constants.Datastore.KEEP_SCREEN_ON)
        val AUTO_UPDATE = booleanPreferencesKey(Constants.Datastore.AUTO_UPDATE)
        val SEND_PLAYBACK_DATA = booleanPreferencesKey(Constants.Datastore.SEND_PLAYBACK_DATA)
        val DOWNLOAD_ON_METERED = booleanPreferencesKey(Constants.Datastore.DOWNLOAD_ON_METERED)
        val OFFLINE_MODE = booleanPreferencesKey(Constants.Datastore.OFFLINE_MODE)
        val EXOPLAYER_CACHE_SIZE = intPreferencesKey(Constants.Datastore.EXOPLAYER_CACHE_SIZE_KEY)
        val THUMBNAIL_CACHE_SIZE = intPreferencesKey(Constants.Datastore.THUMBNAIL_CACHE_SIZE_KEY)
        val APP_VOLUME = intPreferencesKey(Constants.Datastore.APP_VOLUME_KEY)
        val THEME_MODE = stringPreferencesKey(Constants.Datastore.THEME_MODE_KEY)
        val DOWNLOAD_LOCATION = stringPreferencesKey(Constants.Datastore.DOWNLOAD_LOCATION)
        val PLAYLIST_DISPLAY = stringPreferencesKey(Constants.Datastore.PLAYLIST_DISPLAY)
        val AUDIO_QUALITY = stringPreferencesKey(Constants.Datastore.AUDIO_QUALITY)
        val SKIP_SILENCE = booleanPreferencesKey(Constants.Datastore.SKIP_SILENCE)
        val PLAYBACK_SPEED = floatPreferencesKey(Constants.Datastore.PLAYBACK_SPEED)
        val PLAYBACK_PITCH = floatPreferencesKey(Constants.Datastore.PLAYBACK_PITCH)
        val REPEAT_MODE = intPreferencesKey(Constants.Datastore.REPEAT_MODE)
        val AUTO_SYNC_DOWNLOADS = booleanPreferencesKey(Constants.Datastore.AUTO_SYNC_DOWNLOADS)
        val SAVED_QUEUE = stringPreferencesKey(Constants.Datastore.SAVED_QUEUE)
    }

    private val safeData: Flow<Preferences> = context.dataStore.data.catch { e ->
        if (e is IOException) {
            emit(emptyPreferences())
        } else {
            throw e
        }
    }

    suspend fun <T> save(key: Preferences.Key<T>, value: T) {
        when (key) {
            PreferenceKeys.USE_SPECIAL_LANGUAGE if value is Boolean ->
                setSpecialLanguageSync(context, value)

            PreferenceKeys.EXOPLAYER_CACHE_SIZE if value is Int ->
                setExoPlayerCacheSizeMbSync(context, value)

            PreferenceKeys.THUMBNAIL_CACHE_SIZE if value is Int ->
                setThumbnailCacheSizeMbSync(context, value)
        }
        context.dataStore.edit {
            it[key] = value
        }
    }

    val settings = safeData.map {
        // App defaults
        val updateChannel = parseUpdateChannel(it[UPDATE_CHANNEL], BuildConfig.IS_BETA)
        val useSpecialLanguage = it[USE_SPECIAL_LANGUAGE] ?: false
        val useAudioOffload = it[USE_AUDIO_OFFLOAD] ?: false
        val keepScreenOn = it[KEEP_SCREEN_ON] ?: false
        val updateChecking = it[AUTO_UPDATE] ?: true
        val sendPlaybackData = it[SEND_PLAYBACK_DATA] ?: false
        val downloadOnMetered = it[DOWNLOAD_ON_METERED] ?: false
        val offlineMode = it[OFFLINE_MODE] ?: false
        val exoPlayerCacheSize =
            it[EXOPLAYER_CACHE_SIZE] ?: Constants.Cache.Audio.DEFAULT_SIZE_MB
        val thumbnailCacheSize =
            it[THUMBNAIL_CACHE_SIZE] ?: Constants.Cache.Thumbnail.DEFAULT_SIZE_MB
        val appVolume = it[APP_VOLUME] ?: Constants.Player.Volume.DEFAULT_PERCENT
        val themeMode =
            it[THEME_MODE]?.let { modeStr -> ThemeMode.fromString(modeStr) } ?: ThemeMode.SYSTEM
        val cookies = Cookies(it[COOKIES]?.let(CookieCrypto::decrypt).orEmpty())
        val dataSyncId = it[DATA_SYNC_ID]?.takeUnless { id -> id.isNullOrInvalidId() }
        val downloadLocation = it[DOWNLOAD_LOCATION]
            ?.takeIf { loc -> loc.isNotBlank() }
            ?.let { loc -> runCatching { loc.toUri() }.getOrNull() }
        val playlistDisplay =
            PlaylistDisplay.entries.find { s -> s.name == it[PLAYLIST_DISPLAY] }
                ?: PlaylistDisplay.CARD
        val audioQuality = AudioQuality.fromString(it[AUDIO_QUALITY])
        val skipSilence = it[SKIP_SILENCE] ?: false
        val playbackSpeed = it[PLAYBACK_SPEED] ?: 1.0f
        val playbackPitch = it[PLAYBACK_PITCH] ?: 1.0f
        val repeatMode = it[REPEAT_MODE] ?: 0
        val autoSyncDownloads = it[AUTO_SYNC_DOWNLOADS] ?: true

        UmihiSettings(
            updateChannel = updateChannel,
            cookies = cookies,
            dataSyncId = dataSyncId,
            useSpecialLanguage = useSpecialLanguage,
            useAudioOffload = useAudioOffload,
            keepScreenOn = keepScreenOn,
            sendPlaybackData = sendPlaybackData,
            updateChecking = updateChecking,
            downloadOnMetered = downloadOnMetered,
            offlineMode = offlineMode,
            exoPlayerCacheSizeMB = exoPlayerCacheSize,
            thumbnailCacheSizeMB = thumbnailCacheSize,
            appVolume = appVolume,
            themeMode = themeMode,
            downloadLocation = downloadLocation,
            playlistDisplay = playlistDisplay,
            audioQuality = audioQuality,
            skipSilence = skipSilence,
            playbackSpeed = playbackSpeed,
            playbackPitch = playbackPitch,
            repeatMode = repeatMode,
            autoSyncDownloads = autoSyncDownloads,
        )
    }

    suspend fun getSettings(): UmihiSettings {
        return settings.first()
    }

    val cookies = safeData.map {
        Cookies(it[COOKIES]?.let(CookieCrypto::decrypt).orEmpty())
    }

    val dataSyncId: Flow<String?> = flow {
        safeData.collect { prefs ->
            val id = prefs[DATA_SYNC_ID]
            if (id.isNullOrInvalidId()) {
                if (id != null) {
                    context.dataStore.edit { it.remove(DATA_SYNC_ID) }
                }
                emit(null)
            } else {
                emit(id)
            }
        }
    }

    suspend fun saveCookies(cookies: Cookies) {
        context.dataStore.edit {
            it[COOKIES] = CookieCrypto.encrypt(cookies.toRawCookie())
        }
    }

    suspend fun logOut() {
        saveCookies(Cookies())
        saveDataSyncId("")
    }

    suspend fun saveDataSyncId(newId: String) {
        if (newId.isNullOrInvalidId()) {
            context.dataStore.edit { it.remove(DATA_SYNC_ID) }
            return
        }
        context.dataStore.edit {
            it[DATA_SYNC_ID] = newId
        }
    }

    suspend fun saveQueueState(state: SavedQueueState) {
        val encoded = queueJson.encodeToString(state)
        context.dataStore.edit {
            it[SAVED_QUEUE] = encoded
        }
    }

    suspend fun getSavedQueueState(): SavedQueueState? {
        return runCatching {
            val raw = safeData.first()[SAVED_QUEUE] ?: return null
            if (raw.isBlank()) return null
            queueJson.decodeFromString<SavedQueueState>(raw)
        }.getOrNull()
    }

    suspend fun clearSavedQueueState() {
        context.dataStore.edit {
            it.remove(SAVED_QUEUE)
        }
    }

    suspend fun debugPrintAllPreferences() {
        val prefs = safeData.first()
        LogHelper.printd("=== All preferences ===")
        prefs.asMap().forEach { (key, value) ->
            LogHelper.printd("  $key = $value")
        }
        LogHelper.printd("========================")
    }


    enum class UpdateChannel {
        Stable,
        Beta
    }

    companion object {
        private const val LOCALE_PREFS = "umihi_locale_prefs"
        private const val SYNC_PREFS = "umihi_sync_prefs"
        private val queueJson = Json { ignoreUnknownKeys = true }

        fun parseUpdateChannel(raw: String?, isBetaBuild: Boolean): UpdateChannel {
            return UpdateChannel.entries.find { entry -> entry.name == raw }
                ?: if (isBetaBuild) UpdateChannel.Beta else UpdateChannel.Stable
        }

        fun isSpecialLanguageEnabledSync(context: Context): Boolean =
            context.getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE)
                .getBoolean(Constants.Datastore.USE_SPECIAL_LANGUAGE, false)

        fun setSpecialLanguageSync(context: Context, enabled: Boolean) {
            context.getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(Constants.Datastore.USE_SPECIAL_LANGUAGE, enabled)
                .apply()
        }

        fun getExoPlayerCacheSizeMbSync(context: Context): Int =
            context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
                .getInt(Constants.Datastore.EXOPLAYER_CACHE_SIZE_KEY, Constants.Cache.Audio.DEFAULT_SIZE_MB)
                .coerceIn(Constants.Cache.Audio.MIN_SIZE_MB, Constants.Cache.Audio.MAX_SIZE_MB)

        fun setExoPlayerCacheSizeMbSync(context: Context, sizeMb: Int) {
            val clamped = sizeMb.coerceIn(Constants.Cache.Audio.MIN_SIZE_MB, Constants.Cache.Audio.MAX_SIZE_MB)
            context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(Constants.Datastore.EXOPLAYER_CACHE_SIZE_KEY, clamped)
                .apply()
        }

        fun getThumbnailCacheSizeMbSync(context: Context): Int =
            context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
                .getInt(Constants.Datastore.THUMBNAIL_CACHE_SIZE_KEY, Constants.Cache.Thumbnail.DEFAULT_SIZE_MB)
                .coerceIn(Constants.Cache.Thumbnail.MIN_SIZE_MB, Constants.Cache.Thumbnail.MAX_SIZE_MB)

        fun setThumbnailCacheSizeMbSync(context: Context, sizeMb: Int) {
            val clamped = sizeMb.coerceIn(Constants.Cache.Thumbnail.MIN_SIZE_MB, Constants.Cache.Thumbnail.MAX_SIZE_MB)
            context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(Constants.Datastore.THUMBNAIL_CACHE_SIZE_KEY, clamped)
                .apply()
        }
    }

}