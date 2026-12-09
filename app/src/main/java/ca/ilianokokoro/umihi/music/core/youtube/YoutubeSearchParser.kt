package ca.ilianokokoro.umihi.music.core.youtube

import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import ca.ilianokokoro.umihi.music.extensions.toTimeString
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.PlaylistType
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.youtube.MixPage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object YoutubeSearchParser {

    fun extractSearchAutocompleteResults(jsonString: String): List<String> {
        val json = Json.parseToJsonElement(jsonString)

        return json.safeObject()
            ?.get("contents")
            ?.safeArray()
            ?.flatMap { section ->
                section.safeObject()
                    ?.get("searchSuggestionsSectionRenderer")
                    ?.safeObject()
                    ?.get("contents")
                    ?.safeArray()
                    ?.mapNotNull { item ->
                        item.safeObject()
                            ?.get("searchSuggestionRenderer")
                            ?.safeObject()
                            ?.get("suggestion")
                            ?.safeObject()
                            ?.get("runs")
                            ?.safeArray()
                            ?.mapNotNull { run ->
                                run.safeObject()
                                    ?.get("text")
                                    ?.jsonPrimitive
                                    ?.contentOrNull
                            }
                            ?.joinToString("")
                    }
                    ?: emptyList()
            }
            ?: emptyList()
    }

    fun extractSearchResults(jsonString: String): List<Song> {
        val json = Json.parseToJsonElement(jsonString).jsonObject

        val tabs = json["contents"]
            ?.safeObject()?.get("tabbedSearchResultsRenderer")
            ?.safeObject()?.get("tabs")
            ?.safeArray() ?: return emptyList()

        val selectedTab = tabs.firstOrNull {
            it.safeObject()?.get("tabRenderer")
                ?.safeObject()?.get("selected")
                ?.jsonPrimitive?.booleanOrNull == true
        }?.safeObject()?.get("tabRenderer")?.safeObject() ?: return emptyList()

        val contents = selectedTab["content"]
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()?.get("contents")
            ?.safeArray() ?: return emptyList()

        val songRendererList =
            contents
                .firstNotNullOfOrNull {
                    it.safeObject()?.get("musicShelfRenderer")
                        ?.safeObject()?.get("contents")
                        ?.safeArray()
                }
                ?: return emptyList()

        return songRendererList.mapNotNull { YoutubePlaylistParser.extractSong(it) }
    }

    fun extractPlaylistSearchResults(jsonString: String): List<PlaylistInfo> {
        val json = Json.parseToJsonElement(jsonString).jsonObject

        val tabs = json["contents"]
            ?.safeObject()?.get("tabbedSearchResultsRenderer")
            ?.safeObject()?.get("tabs")
            ?.safeArray() ?: return emptyList()

        val selectedTab = tabs.firstOrNull {
            it.safeObject()?.get("tabRenderer")
                ?.safeObject()?.get("selected")
                ?.jsonPrimitive?.booleanOrNull == true
        }?.safeObject()?.get("tabRenderer")?.safeObject() ?: return emptyList()

        val contents = selectedTab["content"]
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()?.get("contents")
            ?.safeArray() ?: return emptyList()

        val itemList = contents.firstNotNullOfOrNull {
            it.safeObject()?.get("musicShelfRenderer")
                ?.safeObject()?.get("contents")
                ?.safeArray()
        } ?: return emptyList()

        return itemList.mapNotNull { item ->
            val renderer = item.safeObject()
                ?.get("musicResponsiveListItemRenderer")
                ?.safeObject()
                ?: return@mapNotNull null

            val browseId = renderer["navigationEndpoint"]
                ?.safeObject()?.get("browseEndpoint")
                ?.safeObject()?.get("browseId")
                ?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null

            val title = YoutubePlaylistParser.getSongInfo(renderer, SongInfoType.TITLE)
                .takeIf { it.isNotBlank() } ?: return@mapNotNull null

            val coverHref = YoutubeUrlParser.getBestThumbnailUrl(renderer["thumbnail"])

            PlaylistInfo(
                id = browseId,
                title = title,
                coverHref = coverHref,
                type = PlaylistType.AUTOGENERATED,
            )
        }
    }

    fun extractMixPage(jsonString: String): MixPage {
        val root = Json.parseToJsonElement(jsonString).safeObject() ?: return MixPage()
        val panel = findMixPanel(root) ?: return MixPage()

        return MixPage(
            songs = parseMixPanelContents(panel["contents"]?.safeArray()),
            continuation = extractNextMixContinuation(panel)
        )
    }

    private fun findMixPanel(root: JsonObject): JsonObject? {
        val continuationPanel = root["continuationContents"]?.safeObject()
            ?.get("playlistPanelContinuation")?.safeObject()

        if (continuationPanel != null) {
            return continuationPanel
        }

        return root["contents"]?.safeObject()
            ?.get("singleColumnMusicWatchNextResultsRenderer")?.safeObject()
            ?.get("tabbedRenderer")?.safeObject()
            ?.get("watchNextTabbedResultsRenderer")?.safeObject()
            ?.get("tabs")?.safeArray()
            ?.firstNotNullOfOrNull { tab ->
                tab.safeObject()?.get("tabRenderer")?.safeObject()
                    ?.get("content")?.safeObject()
                    ?.get("musicQueueRenderer")?.safeObject()
                    ?.get("content")?.safeObject()
                    ?.get("playlistPanelRenderer")?.safeObject()
            }
    }

    private fun parseMixPanelContents(contents: JsonArray?): List<Song> {
        if (contents == null) {
            return emptyList()
        }

        return contents.mapNotNull { item ->
            val itemObject = item.safeObject() ?: return@mapNotNull null
            val renderer = itemObject["playlistPanelVideoRenderer"]?.safeObject()
                ?: itemObject["playlistPanelVideoWrapperRenderer"]
                    ?.safeObject()
                    ?.get("primaryRenderer")
                    ?.safeObject()
                    ?.get("playlistPanelVideoRenderer")
                    ?.safeObject()
                ?: return@mapNotNull null

            val videoId = renderer["videoId"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val title = renderer["title"]?.safeObject()
                ?.get("runs")?.safeArray()
                ?.mapNotNull { run ->
                    run.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull
                }
                ?.joinToString("")
                .orEmpty()
            val artists = renderer["longBylineText"]?.safeObject()
                ?.get("runs")?.safeArray()
                ?.mapNotNull { run ->
                    run.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull
                }
                ?.joinToString("")
                ?.substringBefore(" • ")
                .orEmpty()
            val duration = renderer["lengthText"]?.safeObject()
                ?.get("runs")?.safeArray()
                ?.firstOrNull()
                ?.safeObject()
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty()

            Song(
                youtubeId = videoId,
                title = title,
                artists = artists,
                duration = duration,
                thumbnailHref = YoutubeUrlParser.getBestThumbnailUrl(renderer["thumbnail"]),
                isAvailable = renderer["unplayableText"] == null
            )
        }
    }

    private fun extractNextMixContinuation(panel: JsonObject): String? {
        return panel["continuations"]?.safeArray()
            ?.firstNotNullOfOrNull { continuation ->
                continuation.safeObject()
                    ?.get("nextRadioContinuationData")?.safeObject()
                    ?.get("continuation")?.jsonPrimitive?.contentOrNull
            }
    }

    fun extractSongInfo(jsonString: String): Song {
        val json = Json.parseToJsonElement(jsonString).jsonObject
        val details = json["videoDetails"]?.safeObject()

        val videoId = details?.get("videoId")?.jsonPrimitive?.contentOrNull ?: ""
        val title = details?.get("title")?.jsonPrimitive?.contentOrNull ?: ""

        val artists = details?.get("author")?.jsonPrimitive?.contentOrNull ?: ""
        val lengthSeconds: Int =
            details?.get("lengthSeconds")?.jsonPrimitive?.contentOrNull?.toInt()
                ?: 0

        val isExplicit = json["microformat"]
            ?.safeObject()?.get("microformatDataRenderer")
            ?.safeObject()?.get("familySafe")
            ?.jsonPrimitive?.booleanOrNull
            ?.let { !it }
            ?: false

        return Song(
            youtubeId = videoId,
            title = title,
            artists = artists,
            duration = lengthSeconds.toTimeString(),
            thumbnailHref = YoutubeUrlParser.getBestThumbnailUrl(details?.get("thumbnail")),
            isExplicit = isExplicit
        )
    }
}
