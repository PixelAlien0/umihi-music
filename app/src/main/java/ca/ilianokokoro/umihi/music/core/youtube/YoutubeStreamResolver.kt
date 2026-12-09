package ca.ilianokokoro.umihi.music.core.youtube

import android.content.Context
import android.widget.Toast
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.UmihiHttpClient
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.ConnectivityHelper
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import ca.ilianokokoro.umihi.music.extensions.getClientName
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.enums.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import org.schabi.newpipe.extractor.ServiceList
import kotlin.time.Duration.Companion.milliseconds

object YoutubeStreamResolver {

    suspend fun getSongPlayerUrl(
        context: Context,
        song: Song,
        allowLocal: Boolean = false
    ): String {
        val container = context.appContainer
        val localSongRepository = container.database.songRepository()
        var savedSong: Song? = null
        try {
            savedSong = localSongRepository.getSong(song.youtubeId)
        } catch (ex: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    context.getString(R.string.failed_get_local_song),
                    Toast.LENGTH_LONG
                ).show()
            }
            printe(ex.toString())
        }

        if (savedSong != null) {
            if (allowLocal && savedSong.audioFilePath != null) {
                printd("[${song.youtubeId}] Was downloaded")
                return savedSong.audioFilePath
            }

            if (savedSong.streamUrl != null) {
                if (isYoutubeUrlValid(savedSong.streamUrl)) {
                    printd("[${song.youtubeId}] Got url from saved")
                    return savedSong.streamUrl
                }
                printd("[${song.youtubeId}] Saved url was invalid")
            }
        }

        val quality = runCatching {
            container.datastoreRepository.getSettings().audioQuality
        }.getOrDefault(AudioQuality.AUTO)

        val maxBitrateBps = when (quality) {
            AudioQuality.AUTO -> if (ConnectivityHelper.isMeteredNetwork(context)) {
                AudioQuality.MEDIUM.maxBitrateBps
            } else {
                null
            }
            else -> quality.maxBitrateBps
        }

        val newUri = getSongUrlFromYoutube(song, maxBitrateBps = maxBitrateBps)
        localSongRepository.setStreamUrl(songId = song.youtubeId, streamUrl = newUri)
        printd("[${song.youtubeId}] Got url from YouTube and saved song")
        return newUri
    }

    fun <T> selectAudioFormatByBitrate(
        items: List<T>,
        bitrateSelector: (T) -> Int,
        maxBitrateBps: Int?,
    ): T? {
        if (items.isEmpty()) return null
        if (maxBitrateBps == null) {
            return items.maxByOrNull(bitrateSelector)
        }
        return items
            .filter { bitrateSelector(it) in 1..maxBitrateBps }
            .maxByOrNull(bitrateSelector)
            ?: items.minByOrNull { bitrateSelector(it).takeIf { b -> b > 0 } ?: Int.MAX_VALUE }
    }

    private suspend fun getSongUrlFromYoutube(
        song: Song,
        retries: Int = Constants.YoutubeApi.RETRY_COUNT,
        maxBitrateBps: Int? = null,
    ): String {
        var lastError: Throwable? = null

        val fastUrl = resolveAnonymousStreamUrl(song.youtubeId, maxBitrateBps)

        if (fastUrl != null) {
            return fastUrl
        }

        printd("${song.youtubeId} : Falling back to NewPipe")
        repeat(retries) { attempt ->
            try {
                return withContext(Dispatchers.IO) {
                    resolveNewPipeStreamUrl(song, maxBitrateBps)
                }
            } catch (e: Throwable) {
                lastError = e

                printe(
                    "${song.youtubeId} : Failed attempt ${attempt + 1}/$retries with NewPipe: " +
                            "${e::class.simpleName}: ${e.message ?: "no message"}"
                )

                if (attempt < retries - 1) {
                    delay((Constants.YoutubeApi.RETRY_DELAY * (attempt + 1)).milliseconds)
                }
            }
        }

        throw Exception(
            "${song.youtubeId} : Fatal fail. Could not get it after $retries attempts",
            lastError
        )
    }

    private suspend fun resolveAnonymousStreamUrl(
        videoId: String,
        maxBitrateBps: Int? = null,
    ): String? = withContext(Dispatchers.IO) {
        suspend fun executeRequest(client: JsonObject): String {
            val response = YoutubeApiClient.getPlayerInfo(
                videoId = videoId,
                client = client,
                visitorData = visitorData,
            )

            return extractStreamFromRawResponse(response, maxBitrateBps)
        }

        val softCap = Constants.YoutubeApi.SOFT_TRIES_PER_CLIENT
        val hardCap = Constants.YoutubeApi.HARD_TRIES_PER_CLIENT

        var totalRequests = 0

        for (client in Constants.YoutubeApi.Client.FALLBACK_ORDER) {
            val clientName = client.getClientName()
            var hardTries = 0
            var softTries = 0

            while (hardTries < hardCap && softTries < softCap) {
                val previousVisitorData = visitorData

                totalRequests++
                val errorMessage = try {
                    val stream = executeRequest(client)
                    printd(
                        "[$clientName] Resolved stream in $totalRequests total request(s)"
                    )
                    return@withContext stream
                } catch (ex: Exception) {
                    ex.message
                }

                val visitorDataUpdated = previousVisitorData != visitorData
                hardTries++

                if (visitorDataUpdated) {
                    printd("[$clientName] Updating visitor data")
                    continue
                }

                softTries++
                printe("[$clientName] $errorMessage")
            }
        }

        null
    }

    private fun resolveNewPipeStreamUrl(song: Song, maxBitrateBps: Int? = null): String {
        val service = ServiceList.YouTube
        val extractor = service.getStreamExtractor(song.youtubeUrl)

        extractor.fetchPage()

        val validStreams = extractor.audioStreams
            .filter { it.content.isNotBlank() }

        val bestAudioStream = selectAudioFormatByBitrate(
            items = validStreams,
            bitrateSelector = { it.averageBitrate * 1000 },
            maxBitrateBps = maxBitrateBps
        ) ?: error("No valid audio streams found")

        return bestAudioStream.content
    }

    private suspend fun extractStreamFromRawResponse(
        text: String,
        maxBitrateBps: Int? = null,
    ): String {
        val root = Json.parseToJsonElement(text).jsonObject

        val newVisitorData = root["responseContext"]
            ?.safeObject()
            ?.get("visitorData")
            ?.jsonPrimitive
            ?.contentOrNull

        if (newVisitorData != null && newVisitorData != visitorData) {
            visitorData = newVisitorData
        }

        val status = root["playabilityStatus"]
            ?.safeObject()
            ?.get("status")
            ?.jsonPrimitive
            ?.contentOrNull

        val reason = root["playabilityStatus"]
            ?.safeObject()
            ?.get("reason")
            ?.jsonPrimitive
            ?.contentOrNull

        val audioFormats = root["streamingData"]
            ?.safeObject()
            ?.get("adaptiveFormats")
            ?.safeArray()
            ?.asSequence()
            ?.mapNotNull { it.safeObject() }
            ?.filter {
                it["url"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true
            }
            ?.filter {
                it["mimeType"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.startsWith("audio/", ignoreCase = true) == true
            }
            ?.toList()
            .orEmpty()

        val directUrl = selectAudioFormatByBitrate(
            items = audioFormats,
            bitrateSelector = { it["bitrate"]?.jsonPrimitive?.intOrNull ?: 0 },
            maxBitrateBps = maxBitrateBps
        )?.get("url")
            ?.jsonPrimitive
            ?.contentOrNull

        if (directUrl == null) {
            throw Exception("($status) $reason")
        }

        if (!isYoutubeUrlValid(directUrl)) {
            throw Exception("($status) Url was invalid")
        }

        return directUrl
    }

    private suspend fun isYoutubeUrlValid(url: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .head()
                .build()

            UmihiHttpClient.client
                .newCall(request)
                .execute()
                .use { response ->
                    response.code in 200..399
                }
        } catch (_: Exception) {
            false
        }
    }
}
