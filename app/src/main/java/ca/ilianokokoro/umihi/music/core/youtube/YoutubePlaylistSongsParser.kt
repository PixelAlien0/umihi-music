package ca.ilianokokoro.umihi.music.core.youtube

import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object YoutubePlaylistSongsParser {
    private val PLAYS_COUNT_REGEX = Regex("""^[\d.,]+\s*[KMBT]?\s+plays?$""", RegexOption.IGNORE_CASE)
    private val YEAR_REGEX = Regex("""^\d{4}$""")
    private val NON_ARTIST_SUBTITLE_TOKENS = setOf("album", "ep", "single", "playlist", "podcast")

    fun getSongInfo(songMap: JsonElement, songInfoIndex: SongInfoType): String {
        return songMap.safeObject()
            ?.get("flexColumns")
            ?.safeArray()
            ?.getOrNull(songInfoIndex.index)
            ?.safeObject()
            ?.get("musicResponsiveListItemFlexColumnRenderer")
            ?.safeObject()
            ?.get("text")
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()
            ?.mapNotNull { run ->
                run.safeObject()
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.contentOrNull
            }
            ?.let { runs ->
                when (songInfoIndex) {
                    SongInfoType.TITLE ->
                        runs.joinToString("")

                    SongInfoType.ARTISTS ->
                        runs
                            .takeWhile { !it.contains(" • ") }
                            .joinToString("")
                }
            }
            ?: ""
    }

    suspend fun extractSongList(
        jsonString: String,
        settings: UmihiSettings,
        onProgress: (Int) -> Unit = {},
        fallbackThumbnail: String = "",
        fallbackArtists: String = "",
    ): List<Song> {
        val json = Json.parseToJsonElement(jsonString).jsonObject
        val (headerThumbnail, headerArtists) = extractHeaderFallbacks(json)
        val resolvedThumbnail = headerThumbnail.ifBlank { fallbackThumbnail }
        val resolvedArtists = headerArtists.ifBlank { fallbackArtists }

        val sectionList = json["contents"]
            ?.safeObject()?.get("twoColumnBrowseResultsRenderer")
            ?.safeObject()?.get("secondaryContents")
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()

        val shelfContents = extractShelfContents(sectionList?.get("contents")?.safeArray())

        if (shelfContents != null) {
            return parseSongsFromContents(
                contents = shelfContents,
                settings = settings,
                onProgress = onProgress,
                fallbackThumbnail = resolvedThumbnail,
                fallbackArtists = resolvedArtists,
            )
        }

        val altSectionContents = json["contents"]
            ?.safeObject()?.get("singleColumnBrowseResultsRenderer")
            ?.safeObject()?.get("tabs")
            ?.safeArray()?.firstOrNull()
            ?.safeObject()?.get("tabRenderer")
            ?.safeObject()?.get("content")
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()?.get("contents")
            ?.safeArray()

        val altContents = extractShelfContents(altSectionContents)

        if (altContents != null) {
            return parseSongsFromContents(
                contents = altContents,
                settings = settings,
                onProgress = onProgress,
                fallbackThumbnail = resolvedThumbnail,
                fallbackArtists = resolvedArtists,
            )
        }

        printd("extractSongList: could not find playlist contents. Root keys: ${json.keys}")

        return emptyList()
    }

    private fun extractShelfContents(sectionContents: JsonArray?): JsonArray? {
        return sectionContents
            ?.firstNotNullOfOrNull { item ->
                val obj = item.safeObject()
                obj?.get("musicPlaylistShelfRenderer")?.safeObject()
                    ?: obj?.get("musicShelfRenderer")?.safeObject()
            }
            ?.get("contents")
            ?.safeArray()
    }

    private fun extractHeaderFallbacks(json: JsonObject): Pair<String, String> {
        val headerRenderer = json["contents"]
            ?.safeObject()?.get("twoColumnBrowseResultsRenderer")
            ?.safeObject()?.get("tabs")
            ?.safeArray()?.firstOrNull()
            ?.safeObject()?.get("tabRenderer")
            ?.safeObject()?.get("content")
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()?.get("contents")
            ?.safeArray()
            ?.firstNotNullOfOrNull { item ->
                val obj = item.safeObject()
                obj?.get("musicResponsiveHeaderRenderer")?.safeObject()
                    ?: obj?.get("musicDetailHeaderRenderer")?.safeObject()
            }
            ?: json["header"]?.safeObject()?.let { header ->
                header["musicDetailHeaderRenderer"]?.safeObject()
                    ?: header["musicResponsiveHeaderRenderer"]?.safeObject()
                    ?: header["musicEditablePlaylistDetailHeaderRenderer"]
                        ?.safeObject()?.get("header")
                        ?.safeObject()?.let { nested ->
                            nested["musicDetailHeaderRenderer"]?.safeObject()
                                ?: nested["musicResponsiveHeaderRenderer"]?.safeObject()
                        }
            }
            ?: return "" to ""

        val headerThumbnail = YoutubeUrlParser.getBestThumbnailUrl(headerRenderer["thumbnail"])
        val headerArtists = extractHeaderArtists(headerRenderer)
        return headerThumbnail to headerArtists
    }

    private fun extractHeaderArtists(headerRenderer: JsonObject): String {
        val straplineText = headerRenderer["straplineTextOne"]
            ?.safeObject()?.get("runs")
            ?.safeArray()
            ?.mapNotNull { run -> run.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull }
            ?.joinToString("")
            ?.trim()
            .orEmpty()

        if (straplineText.isNotBlank()) {
            return straplineText
        }

        val subtitleRuns = headerRenderer["subtitle"]
            ?.safeObject()?.get("runs")
            ?.safeArray()
            ?: return ""

        val linkedArtists = subtitleRuns
            .mapNotNull { element ->
                val run = element.safeObject() ?: return@mapNotNull null
                val hasBrowseEndpoint = run["navigationEndpoint"]
                    ?.safeObject()?.get("browseEndpoint") != null
                if (!hasBrowseEndpoint) return@mapNotNull null
                run["text"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
            }

        if (linkedArtists.isNotEmpty()) {
            return linkedArtists.joinToString(", ")
        }

        return subtitleRuns
            .mapNotNull { element ->
                val text = element.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val normalized = text.lowercase()
                when {
                    text.isBlank() || text == "•" -> null
                    normalized in NON_ARTIST_SUBTITLE_TOKENS -> null
                    YEAR_REGEX.matches(text) -> null
                    else -> text
                }
            }
            .firstOrNull()
            .orEmpty()
    }

    private fun extractContinuationContents(jsonString: String): JsonArray? {
        val json = Json.parseToJsonElement(jsonString).jsonObject

        val appendItems = json["onResponseReceivedActions"]
            ?.safeArray()?.getOrNull(0)
            ?.safeObject()?.get("appendContinuationItemsAction")
            ?.safeObject()?.get("continuationItems")
            ?.safeArray()

        if (appendItems != null) {
            return appendItems
        }

        val continuationContents = json["continuationContents"]?.safeObject()

        val shelfContinuationContents = (
            continuationContents?.get("musicPlaylistShelfContinuation")?.safeObject()
                ?: continuationContents?.get("musicShelfContinuation")?.safeObject()
            )?.get("contents")?.safeArray()

        if (shelfContinuationContents != null) {
            return shelfContinuationContents
        }

        val sectionListContents = continuationContents
            ?.get("sectionListContinuation")
            ?.safeObject()
            ?.get("contents")
            ?.safeArray()

        if (sectionListContents != null) {
            val shelfContentsInSection = extractShelfContents(sectionListContents)
            if (shelfContentsInSection != null) {
                return shelfContentsInSection
            }
        }

        printd(
            "extractContinuationSongs: no continuationItems found. " +
                    "Keys: ${json.keys} | continuationContents keys: ${continuationContents?.keys}"
        )

        return null
    }

    private suspend fun parseSongsFromContents(
        contents: JsonArray?,
        settings: UmihiSettings,
        onProgress: (Int) -> Unit,
        songs: MutableList<Song> = mutableListOf(),
        fallbackThumbnail: String = "",
        fallbackArtists: String = "",
    ): List<Song> {
        var currentContents = contents

        while (true) {
            val page = currentContents ?: break
            var continuationToken: String? = null

            for (shelf in page) {
                val continuationContent = shelf.safeObject()?.get("continuationItemRenderer")

                if (continuationContent != null) {
                    val continuationObject =
                        continuationContent.safeObject()?.get("continuationEndpoint")
                            ?.safeObject()
                    continuationToken = continuationObject
                        ?.get("continuationCommand")
                        ?.safeObject()
                        ?.get("token")
                        ?.jsonPrimitive?.contentOrNull
                        ?: continuationObject
                            ?.get("commandExecutorCommand")
                            ?.safeObject()
                            ?.get("commands")
                            ?.safeArray()
                            ?.firstOrNull { it.safeObject()?.get("continuationCommand") != null }
                            ?.safeObject()
                            ?.get("continuationCommand")
                            ?.safeObject()
                            ?.get("token")
                            ?.jsonPrimitive?.contentOrNull

                    continue
                }

                val song = extractSong(
                    json = shelf,
                    fallbackThumbnail = fallbackThumbnail,
                    fallbackArtists = fallbackArtists,
                ) ?: continue
                songs.add(song)
                onProgress(songs.size)
            }

            currentContents = if (continuationToken != null) {
                extractContinuationContents(
                    YoutubeApiClient.requestContinuation(
                        continuationToken = continuationToken,
                        settings = settings,
                    )
                )
            } else {
                null
            }
        }

        return songs
    }

    fun extractSong(
        json: JsonElement,
        fallbackThumbnail: String = "",
        fallbackArtists: String = "",
    ): Song? {
        val songContent =
            json.safeObject()?.get("musicResponsiveListItemRenderer")?.safeObject() ?: return null
        val thumbnailUrl = songContent["thumbnail"]
            ?.let { YoutubeUrlParser.getBestThumbnailUrl(it) }
            ?.takeIf { it.isNotBlank() }
            ?: fallbackThumbnail

        val unavailable =
            songContent["musicItemRendererDisplayPolicy"]?.jsonPrimitive?.contentOrNull ==
                "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"
        val title = getSongInfo(songContent, SongInfoType.TITLE)
        val parsedArtists = getSongInfo(songContent, SongInfoType.ARTISTS).trim()
        val artists = if (parsedArtists.isBlank() || PLAYS_COUNT_REGEX.matches(parsedArtists)) {
            fallbackArtists
        } else {
            parsedArtists
        }
        val videoId = extractVideoId(songContent) ?: return null

        val setVideoId = songContent["playlistItemData"]
            ?.safeObject()?.get("playlistSetVideoId")
            ?.jsonPrimitive?.contentOrNull
            ?: songContent["playlistItemData"]
                ?.safeObject()?.get("setVideoId")
                ?.jsonPrimitive?.contentOrNull
            ?: extractRemovalSetVideoId(json)

        val duration = extractDuration(songContent)

        val isExplicit = songContent["badges"]
            ?.safeArray()
            ?.any { badge ->
                badge.safeObject()
                    ?.get("musicInlineBadgeRenderer")
                    ?.safeObject()
                    ?.get("icon")
                    ?.safeObject()
                    ?.get("iconType")
                    ?.jsonPrimitive
                    ?.contentOrNull == "MUSIC_EXPLICIT_BADGE"
            } ?: false

        val isLiked = songContent["menu"]
            ?.safeObject()?.get("menuRenderer")
            ?.safeObject()?.get("topLevelButtons")
            ?.safeArray()
            ?.firstOrNull { item ->
                item.safeObject()?.get("likeButtonRenderer") != null
            }
            ?.safeObject()?.get("likeButtonRenderer")
            ?.safeObject()?.get("likeStatus")
            ?.jsonPrimitive?.contentOrNull == "LIKE"

        return Song(
            youtubeId = videoId,
            title = title,
            artists = artists,
            duration = duration,
            thumbnailHref = thumbnailUrl,
            isExplicit = isExplicit,
            isLiked = isLiked,
            isAvailable = !unavailable
        ).also { song ->
            song.setVideoId = setVideoId
        }
    }

    private fun extractVideoId(songContent: JsonObject): String? {
        songContent["playlistItemData"]
            ?.safeObject()?.get("videoId")
            ?.jsonPrimitive?.contentOrNull
            ?.let { return it }

        songContent["flexColumns"]
            ?.safeArray()?.firstOrNull()
            ?.safeObject()?.get("musicResponsiveListItemFlexColumnRenderer")
            ?.safeObject()?.get("text")
            ?.safeObject()?.get("runs")
            ?.safeArray()
            ?.firstNotNullOfOrNull { run ->
                run.safeObject()?.get("navigationEndpoint")
                    ?.safeObject()?.get("watchEndpoint")
                    ?.safeObject()?.get("videoId")
                    ?.jsonPrimitive?.contentOrNull
            }
            ?.let { return it }

        return songContent["overlay"]
            ?.safeObject()?.get("musicItemThumbnailOverlayRenderer")
            ?.safeObject()?.get("content")
            ?.safeObject()?.get("musicPlayButtonRenderer")
            ?.safeObject()?.get("playNavigationEndpoint")
            ?.safeObject()?.get("watchEndpoint")
            ?.safeObject()?.get("videoId")
            ?.jsonPrimitive?.contentOrNull
    }

    private fun extractRemovalSetVideoId(element: JsonElement): String? {
        val jsonObject = element.safeObject() ?: return null
        val actions = jsonObject["playlistEditEndpoint"]
            ?.safeObject()?.get("actions")
            ?.safeArray()
        if (actions != null) {
            for (action in actions) {
                val actionObject = action.safeObject() ?: continue
                if (actionObject["action"]?.jsonPrimitive?.contentOrNull == "ACTION_REMOVE_VIDEO") {
                    actionObject["setVideoId"]
                        ?.jsonPrimitive?.contentOrNull?.let { return it }
                }
            }
        }
        for (value in jsonObject.values) {
            extractRemovalSetVideoId(value)?.let { return it }
        }
        return null
    }

    private fun extractDuration(songContent: JsonObject): String {
        val durationRegex = Regex("""\d+:\d{2}(:\d{2})?""")

        val fixedDuration = songContent["fixedColumns"]
            ?.safeArray()
            ?.firstOrNull()
            ?.safeObject()
            ?.get("musicResponsiveListItemFixedColumnRenderer")
            ?.safeObject()
            ?.get("text")
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()
            ?.firstOrNull()
            ?.safeObject()
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull

        if (fixedDuration != null) {
            return fixedDuration
        }

        val flexColumns = songContent["flexColumns"]
            ?.safeArray()
            ?: return ""

        for (column in flexColumns) {
            val runs = column.safeObject()?.get("musicResponsiveListItemFlexColumnRenderer")
                ?.safeObject()
                ?.get("text")
                ?.safeObject()
                ?.get("runs")
                ?.safeArray()
                ?: continue

            for (run in runs) {
                val text = run.safeObject()?.get("text")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?: continue

                if (durationRegex.matches(text)) {
                    return text
                }
            }
        }

        return ""
    }
}
