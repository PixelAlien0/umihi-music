package ca.ilianokokoro.umihi.music.core.youtube

import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import ca.ilianokokoro.umihi.music.models.AddToPlaylistOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object YoutubeAddToPlaylistParser {

    private val ADD_TO_PLAYLIST_RENDERER_KEYS: Set<String> = setOf(
        "playlistAddToOptionRenderer",
        "addToPlaylistItemRenderer",
        "musicResponsiveListItemRenderer",
        "musicTwoRowItemRenderer",
    )

    fun extractAddToPlaylistOptions(jsonString: String): List<AddToPlaylistOption> {
        val json = Json.parseToJsonElement(jsonString).jsonObject

        val root = json["contents"]
            ?.safeArray()
            ?.firstNotNullOfOrNull { it.safeObject()?.get("addToPlaylistRenderer") }
            ?: return emptyList()

        val collected = mutableListOf<AddToPlaylistOption>()
        collectAddToPlaylistOptions(root, collected)

        val seen = mutableSetOf<String>()
        return collected
            .filter { !isLikedMusicPlaylist(it.playlistId) }
            .filter { seen.add(it.playlistId) }
    }

    private fun isLikedMusicPlaylist(playlistId: String): Boolean {
        return playlistId.removePrefix("VL") == "LM"
    }

    private fun collectAddToPlaylistOptions(
        value: JsonElement?,
        sink: MutableList<AddToPlaylistOption>
    ) {
        when (value) {
            is JsonObject -> {
                ADD_TO_PLAYLIST_RENDERER_KEYS.forEach { key ->
                    value[key]?.safeObject()?.let { renderer ->
                        parseAddToPlaylistOption(renderer)?.let { sink.add(it) }
                    }
                }
                value.forEach { (_, child) -> collectAddToPlaylistOptions(child, sink) }
            }

            is JsonArray -> value.forEach { collectAddToPlaylistOptions(it, sink) }

            else -> Unit
        }
    }

    private fun parseAddToPlaylistOption(renderer: JsonObject): AddToPlaylistOption? {
        val playlistId = findAddToPlaylistPlaylistId(renderer) ?: return null
        val title = extractOptionText(
            renderer,
            "title",
            "text",
            "label",
            "primaryText",
            "header",
            "flexColumns",
        ) ?: return null
        if (title == "Create new playlist" || title == "New playlist") {
            return null
        }

        val thumbnailUrl = YoutubeUrlParser.getBestThumbnailUrl(renderer).takeIf { it.isNotBlank() }

        return AddToPlaylistOption(
            playlistId = playlistId,
            title = title,
            subtitle = extractOptionText(renderer, "subtitle", "secondaryText"),
            thumbnailUrl = thumbnailUrl,
        )
    }

    private fun findAddToPlaylistPlaylistId(value: JsonElement?): String? {
        when (value) {
            is JsonObject -> {
                value["playlistId"]?.jsonPrimitive?.contentOrNull?.let { id ->
                    if (id.isNotBlank()) return id
                }
                value["browseId"]?.jsonPrimitive?.contentOrNull?.let { id ->
                    if (id.startsWith("VL") || id.startsWith("PL")) return id
                }
                value.forEach { (_, child) ->
                    findAddToPlaylistPlaylistId(child)?.let { return it }
                }
            }

            is JsonArray -> value.forEach {
                findAddToPlaylistPlaylistId(it)?.let { id -> return id }
            }

            else -> Unit
        }
        return null
    }

    private fun extractOptionText(renderer: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            if (key == "flexColumns") {
                val text = renderer["flexColumns"]
                    ?.safeArray()
                    ?.firstOrNull()
                    ?.safeObject()
                    ?.get("musicResponsiveListItemFlexColumnRenderer")
                    ?.safeObject()
                    ?.get("text")
                YoutubeUrlParser.extractTextValue(text)?.let { return it }
                continue
            }

            YoutubeUrlParser.extractTextValue(renderer[key])?.let { return it }
        }
        YoutubeUrlParser.extractTextValue(renderer["runs"])?.let { return it }
        return null
    }
}
