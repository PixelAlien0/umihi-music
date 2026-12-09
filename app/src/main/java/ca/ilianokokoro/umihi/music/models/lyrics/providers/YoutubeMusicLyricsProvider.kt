package ca.ilianokokoro.umihi.music.models.lyrics.providers

import ca.ilianokokoro.umihi.music.core.helpers.LogHelper
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeApiClient
import ca.ilianokokoro.umihi.music.models.lyrics.Lyrics
import ca.ilianokokoro.umihi.music.models.lyrics.LyricsProvider
import ca.ilianokokoro.umihi.music.models.lyrics.LyricsQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class YoutubeMusicLyricsProvider : LyricsProvider {
    override val name: String = "YouTube Music"

    override suspend fun getLyrics(query: LyricsQuery): Lyrics? {
        if (query.videoId.isBlank()) {
            return null
        }
        return try {
            val nextJson = YoutubeApiClient.getNext(query.videoId)
            val lyricsBrowseId = extractLyricsBrowseId(nextJson) ?: return null
            val browseJson = YoutubeApiClient.browse(lyricsBrowseId)
            val text = extractLyricsText(browseJson) ?: return null
            Lyrics(lines = emptyList(), unsyncedLyrics = text)
        } catch (e: Exception) {
            LogHelper.printe("YouTube Music lyrics failed: ${e.message}", exception = e)
            null
        }
    }

    private fun extractLyricsBrowseId(jsonString: String): String? {
        val root = Json.parseToJsonElement(jsonString).jsonObject
        val tabs = root["contents"]
            ?.safeObject()?.get("singleColumnMusicWatchNextResultsRenderer")
            ?.safeObject()?.get("tabbedRenderer")
            ?.safeObject()?.get("watchNextTabbedResultsRenderer")
            ?.safeObject()?.get("tabs")
            ?.safeArray() ?: return null

        for (tab in tabs) {
            val endpoint = tab.safeObject()
                ?.get("tabRenderer")?.safeObject()
                ?.get("endpoint")?.safeObject()
                ?.get("browseEndpoint")?.safeObject()
                ?: continue
            val pageType = endpoint["browseEndpointContextSupportedConfigs"]
                ?.safeObject()?.get("browseEndpointContextMusicConfig")
                ?.safeObject()?.get("pageType")
                ?.jsonPrimitive?.contentOrNull
            if (pageType == PAGE_TYPE_LYRICS) {
                return endpoint["browseId"]?.jsonPrimitive?.contentOrNull
            }
        }
        return null
    }

    private fun extractLyricsText(jsonString: String): String? {
        val root = Json.parseToJsonElement(jsonString).jsonObject
        val contents = root["contents"]
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()?.get("contents")
            ?.safeArray() ?: return null

        for (section in contents) {
            val shelf: JsonObject = section.safeObject()
                ?.get("musicDescriptionShelfRenderer")
                ?.safeObject()
                ?: continue
            val text = shelf["description"]
                ?.safeObject()?.get("runs")
                ?.safeArray()
                ?.mapNotNull { it.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")
                ?.trim()
            if (!text.isNullOrBlank()) {
                return text
            }
        }
        return null
    }

    companion object {
        private const val PAGE_TYPE_LYRICS = "MUSIC_PAGE_TYPE_TRACK_LYRICS"
    }
}
