package ca.ilianokokoro.umihi.music.core.youtube

import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.PlaylistType
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object YoutubePlaylistListParser {
    private const val MAX_CONTINUATION_PAGES = 20

    fun extractPlaylistMetadata(jsonString: String): Pair<String?, String?> {
        val json = runCatching { Json.parseToJsonElement(jsonString).jsonObject }.getOrNull()
            ?: return null to null

        val headerRenderer = json["contents"]
            ?.safeObject()?.get("twoColumnBrowseResultsRenderer")
            ?.safeObject()?.get("tabs")
            ?.safeArray()?.firstOrNull()
            ?.safeObject()?.get("tabRenderer")
            ?.safeObject()?.get("content")
            ?.safeObject()?.get("sectionListRenderer")
            ?.safeObject()?.get("contents")
            ?.safeArray()?.firstOrNull()
            ?.safeObject()?.get("musicResponsiveHeaderRenderer")
            ?.safeObject()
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
            ?: return null to null

        val title = YoutubeUrlParser.extractTextValue(headerRenderer["title"])
        val coverHref =
            YoutubeUrlParser.getBestThumbnailUrl(headerRenderer["thumbnail"]).takeIf { it.isNotBlank() }
        return title to coverHref
    }

    suspend fun extractPlaylists(
        jsonString: String,
        settings: UmihiSettings
    ): List<PlaylistInfo> = extractPlaylistsInternal(
        jsonString = jsonString,
        settings = settings,
        seenTokens = mutableSetOf(),
        remainingPages = MAX_CONTINUATION_PAGES,
    )

    private suspend fun extractPlaylistsInternal(
        jsonString: String,
        settings: UmihiSettings,
        seenTokens: MutableSet<String>,
        remainingPages: Int,
    ): List<PlaylistInfo> {
        val json = Json.parseToJsonElement(jsonString).jsonObject
        val playlistInfos = mutableListOf<PlaylistInfo>()

        suspend fun parseGridRenderer(renderer: JsonObject) {
            renderer["items"]
                ?.safeArray()
                ?.forEach { item ->
                    parsePlaylistItem(item)?.let { playlist ->
                        playlistInfos.add(playlist)
                    }
                }

            val continuationToken = renderer["continuations"]
                ?.safeArray()
                ?.firstOrNull()
                ?.safeObject()
                ?.get("nextContinuationData")
                ?.safeObject()
                ?.get("continuation")
                ?.jsonPrimitive
                ?.contentOrNull

            if (continuationToken != null && remainingPages > 0 && seenTokens.add(continuationToken)) {
                val continuationJson = YoutubeApiClient.requestContinuation(
                    continuationToken = continuationToken,
                    settings = settings,
                )
                playlistInfos.addAll(
                    extractPlaylistsInternal(
                        jsonString = continuationJson,
                        settings = settings,
                        seenTokens = seenTokens,
                        remainingPages = remainingPages - 1,
                    )
                )
            }
        }

        suspend fun parseMusicLibraryRenderer(renderer: JsonObject) {
            renderer["contents"]
                ?.safeArray()
                ?.forEach { item ->
                    parseMusicLibraryItem(item)?.let { playlist ->
                        playlistInfos.add(playlist)
                    }
                }

            val continuationToken = renderer["continuations"]
                ?.safeArray()
                ?.firstOrNull()
                ?.safeObject()
                ?.get("nextContinuationData")
                ?.safeObject()
                ?.get("continuation")
                ?.jsonPrimitive
                ?.contentOrNull

            if (continuationToken != null && remainingPages > 0 && seenTokens.add(continuationToken)) {
                val continuationJson = YoutubeApiClient.requestContinuation(
                    continuationToken = continuationToken,
                    settings = settings,
                )
                playlistInfos.addAll(
                    extractPlaylistsInternal(
                        jsonString = continuationJson,
                        settings = settings,
                        seenTokens = seenTokens,
                        remainingPages = remainingPages - 1,
                    )
                )
            }
        }

        val tabs = json["contents"]
            ?.safeObject()
            ?.get("singleColumnBrowseResultsRenderer")
            ?.safeObject()
            ?.get("tabs")
            ?.safeArray()
            ?: json["contents"]
                ?.safeObject()
                ?.get("twoColumnBrowseResultsRenderer")
                ?.safeObject()
                ?.get("tabs")
                ?.safeArray()

        if (tabs != null) {
            val selectedTab = tabs
                .firstOrNull {
                    it.safeObject()?.get("tabRenderer")
                        ?.safeObject()
                        ?.get("selected")
                        ?.jsonPrimitive
                        ?.booleanOrNull == true
                }
                ?.safeObject()?.get("tabRenderer")?.safeObject()

            val sectionList = selectedTab
                ?.get("content")
                ?.safeObject()
                ?.get("sectionListRenderer")
                ?.safeObject()
                ?.get("contents")
                ?.safeArray()

            if (sectionList != null) {
                for (section in sectionList) {
                    val musicLibrary =
                        section.safeObject()?.get("musicLibraryRenderer")?.safeObject()
                    if (musicLibrary != null) {
                        parseMusicLibraryRenderer(musicLibrary)
                        continue
                    }

                    val gridRenderer = section.safeObject()?.get("gridRenderer")?.safeObject()
                    if (gridRenderer != null) {
                        parseGridRenderer(gridRenderer)
                        continue
                    }

                    val nestedSectionList = section.safeObject()
                        ?.get("sectionListRenderer")?.safeObject()
                        ?.get("contents")?.safeArray()
                    if (nestedSectionList != null) {
                        for (nested in nestedSectionList) {
                            val nestedMusicLibrary =
                                nested.safeObject()?.get("musicLibraryRenderer")?.safeObject()
                            if (nestedMusicLibrary != null) {
                                parseMusicLibraryRenderer(nestedMusicLibrary)
                                continue
                            }
                            val nestedGrid =
                                nested.safeObject()?.get("gridRenderer")?.safeObject()
                            if (nestedGrid != null) {
                                parseGridRenderer(nestedGrid)
                                continue
                            }
                        }
                    }
                }
            } else if (selectedTab != null) {
                val tabContent = selectedTab["content"]?.safeObject()
                val directMusicLibrary = tabContent?.get("musicLibraryRenderer")?.safeObject()
                if (directMusicLibrary != null) {
                    parseMusicLibraryRenderer(directMusicLibrary)
                }
                val directGrid = tabContent?.get("gridRenderer")?.safeObject()
                if (directGrid != null) {
                    parseGridRenderer(directGrid)
                }
                if (directMusicLibrary == null && directGrid == null) {
                    printd("extractPlaylists: tab content has no recognizable renderer. Keys: ${tabContent?.keys}")
                }
            }
        } else {
            printd("extractPlaylists: no tabbed browse result found (may be continuation response)")
        }

        val gridContinuation = json["continuationContents"]
            ?.safeObject()
            ?.get("gridContinuation")
            ?.safeObject()
        if (gridContinuation != null) {
            parseGridRenderer(gridContinuation)
        }

        val musicLibraryContinuation = json["continuationContents"]
            ?.safeObject()
            ?.get("musicLibraryContinuation")
            ?.safeObject()
        if (musicLibraryContinuation != null) {
            parseMusicLibraryRenderer(musicLibraryContinuation)
        }

        if (playlistInfos.isEmpty() && tabs == null && gridContinuation == null && musicLibraryContinuation == null) {
            printd("extractPlaylists: no playlists found in any recognizable structure. Root keys: ${json.keys}")
        }

        return playlistInfos.distinctBy {
            it.id.removePrefix("VL")
        }
    }

    private fun parsePlaylistItem(item: JsonElement): PlaylistInfo? {
        val playlistRenderer = item.safeObject()?.get("musicTwoRowItemRenderer")
            ?.safeObject()
            ?: return null

        val navigationEndpoint = playlistRenderer["navigationEndpoint"]
            ?.safeObject()
            ?: return null

        if (navigationEndpoint["createPlaylistEndpoint"] != null) {
            return null
        }

        val browseId = navigationEndpoint["browseEndpoint"]
            ?.safeObject()
            ?.get("browseId")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: return null

        val title = playlistRenderer["title"]
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()
            ?.getOrNull(0)
            ?.safeObject()
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: return null

        val subtitle = playlistRenderer["subtitle"]
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()

        val thumbnailRenderer = playlistRenderer["thumbnailRenderer"]
            ?: return null

        val thumbnailUrl = YoutubeUrlParser.getBestThumbnailUrl(thumbnailRenderer)

        val playlistInfo = PlaylistInfo(
            id = browseId,
            title = title,
            coverHref = thumbnailUrl,
            type = detectPlaylistType(playlistRenderer)
        )
        playlistInfo.songCount = extractTrackCount(subtitle)
        return playlistInfo
    }

    private fun parseMusicLibraryItem(item: JsonElement): PlaylistInfo? {
        val renderer = item.safeObject()?.get("musicLibraryItemRenderer")
            ?.safeObject()
            ?: return null

        val navigationEndpoint = renderer["navigationEndpoint"]
            ?.safeObject()
            ?: return null

        val browseId = navigationEndpoint["browseEndpoint"]
            ?.safeObject()
            ?.get("browseId")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: return null

        val title = renderer["title"]
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()
            ?.getOrNull(0)
            ?.safeObject()
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: return null

        val thumbnailRenderer = renderer["thumbnailRenderer"]
            ?: return null

        val thumbnailUrl = YoutubeUrlParser.getBestThumbnailUrl(thumbnailRenderer)

        val playlistInfo = PlaylistInfo(
            id = browseId,
            title = title,
            coverHref = thumbnailUrl,
            type = detectPlaylistType(renderer)
        )

        val subtitle = renderer["subtitle"]
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()

        playlistInfo.songCount = extractTrackCount(subtitle)
        return playlistInfo
    }

    private fun detectPlaylistType(renderer: JsonObject): PlaylistType {
        val menuItems = renderer["menu"]
            ?.safeObject()
            ?.get("menuRenderer")
            ?.safeObject()
            ?.get("items")
            ?.safeArray()
            ?: return PlaylistType.AUTOGENERATED

        var saved = false
        for (item in menuItems) {
            val itemObject = item.safeObject() ?: continue

            val navigationRenderer = itemObject["menuNavigationItemRenderer"]?.safeObject()
            val navigationEndpoint = navigationRenderer?.get("navigationEndpoint")?.safeObject()

            if (navigationEndpoint?.get("playlistEditorEndpoint") != null ||
                navigationEndpoint?.get("playlistDeleteEndpoint") != null
            ) {
                return PlaylistType.CREATED_BY_USER
            }

            if (isLibrarySaveToggle(itemObject["toggleMenuServiceItemRenderer"]?.safeObject())) {
                saved = true
            }

            val serviceEndpoint = itemObject["menuServiceItemRenderer"]
                ?.safeObject()
                ?.get("serviceEndpoint")
                ?.safeObject()

            val confirmEndpoint = navigationEndpoint
                ?.get("confirmDialogEndpoint")?.safeObject()
                ?.get("confirmEndpoint")?.safeObject()

            if (isLibraryRemoveEndpoint(serviceEndpoint) ||
                isLibraryRemoveEndpoint(navigationEndpoint) ||
                isLibraryRemoveEndpoint(confirmEndpoint)
            ) {
                saved = true
            }

            val iconType =
                (navigationRenderer ?: itemObject["menuServiceItemRenderer"]?.safeObject())
                    ?.get("icon")?.safeObject()
                    ?.get("iconType")?.jsonPrimitive?.contentOrNull
            if (iconType == "LIBRARY_REMOVE") {
                saved = true
            }
        }

        return if (saved) PlaylistType.SAVED else PlaylistType.AUTOGENERATED
    }

    private fun isLibraryRemoveEndpoint(endpoint: JsonObject?): Boolean =
        endpoint?.keys?.any { key ->
            key.contains("Library", ignoreCase = true) && key.contains("Remove", ignoreCase = true)
        } == true

    private fun isLibrarySaveToggle(toggleRenderer: JsonObject?): Boolean {
        if (toggleRenderer?.get("isToggled")?.jsonPrimitive?.booleanOrNull != true) {
            return false
        }

        val hasLikeEndpoint = toggleRenderer["toggledServiceEndpoint"]
            ?.safeObject()?.get("likeEndpoint") != null
        return hasLikeEndpoint || toggleRenderer["toggledText"]
            ?.safeObject()?.get("runs")?.safeArray()
            ?.any { run ->
                run.safeObject()?.get("text")?.jsonPrimitive
                    ?.contentOrNull?.contains("library", ignoreCase = true) == true
            } == true
    }

    fun extractTrackCount(runs: JsonArray?): Int? {
        return runs
            ?.getOrNull(2)
            ?.safeObject()
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.substringBefore(' ')
            ?.filter(Char::isDigit)
            ?.toIntOrNull()
    }

    fun extractCreatedPlaylist(jsonString: String): PlaylistInfo? {
        val json = Json.parseToJsonElement(jsonString).jsonObject

        val renderer = json["actions"]
            ?.safeArray()
            ?.firstNotNullOfOrNull { action ->
                action.safeObject()?.get("handlePlaylistCreationCommand")
                    ?.safeObject()
                    ?.get("createdPlaylist")
                    ?.safeObject()
                    ?.get("musicTwoRowItemRenderer")
                    ?.safeObject()
            }
            ?: return null

        val title = renderer["title"]
            ?.safeObject()
            ?.get("runs")
            ?.safeArray()
            ?.getOrNull(0)
            ?.safeObject()
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: return null

        val browseId = renderer["navigationEndpoint"]
            ?.safeObject()
            ?.get("browseEndpoint")
            ?.safeObject()
            ?.get("browseId")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: return null

        val thumbnailUrl = YoutubeUrlParser.getBestThumbnailUrl(
            renderer["thumbnailRenderer"] ?: return null
        )

        val playlistInfo = PlaylistInfo(
            id = browseId,
            title = title,
            coverHref = thumbnailUrl,
            type = PlaylistType.CREATED_BY_USER
        )
        playlistInfo.songCount = 0
        return playlistInfo
    }
}
