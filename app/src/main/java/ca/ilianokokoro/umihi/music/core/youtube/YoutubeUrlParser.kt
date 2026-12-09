package ca.ilianokokoro.umihi.music.core.youtube

import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeArray
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.safeObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object YoutubeUrlParser {
    private val YOUTUBE_HOSTS = setOf(
        "youtu.be",
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
    )

    private val VIDEO_PATH_PREFIXES = setOf("v", "embed", "shorts", "live")

    private val THUMBNAIL_KEYS = listOf(
        "musicThumbnailRenderer",
        "croppedSquareThumbnailRenderer",
        "thumbnailRenderer",
        "thumbnail",
        "thumbnails",
        "foregroundThumbnail",
    )

    fun extractYouTubeVideoId(url: String): String? {
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        val host = httpUrl.host.lowercase()
        if (host !in YOUTUBE_HOSTS) {
            return null
        }

        if (host == "youtu.be") {
            return httpUrl.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
        }

        httpUrl.queryParameter("v")?.takeIf { it.isNotBlank() }?.let { return it }

        val segments = httpUrl.pathSegments
        val prefix = segments.firstOrNull()?.lowercase()
        if (prefix in VIDEO_PATH_PREFIXES) {
            return segments.getOrNull(1)?.takeIf { it.isNotBlank() }
        }

        return null
    }

    fun extractYouTubePlaylistId(url: String): String? {
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        val host = httpUrl.host.lowercase()
        if (host !in YOUTUBE_HOSTS || host == "youtu.be") {
            return null
        }
        return httpUrl.queryParameter("list")?.takeIf { it.isNotBlank() }
    }

    fun getBestThumbnailUrl(element: JsonElement?): String {
        when (element) {
            is JsonArray -> element.asReversed().forEach { item ->
                getBestThumbnailUrl(item).takeIf { it.isNotBlank() }?.let { return it }
            }

            is JsonObject -> {
                THUMBNAIL_KEYS.forEach { key ->
                    getBestThumbnailUrl(element[key]).takeIf { it.isNotBlank() }?.let { return it }
                }
                element["url"]?.jsonPrimitive?.contentOrNull?.let { return it }
            }

            else -> Unit
        }
        return ""
    }

    fun extractTextValue(element: JsonElement?): String? {
        if (element is JsonArray) {
            return element.mapNotNull { run ->
                run.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull
            }
                .joinToString("")
                .takeIf { it.isNotBlank() }
        }

        val obj = element?.safeObject() ?: return null
        return obj["runs"]
            ?.safeArray()
            ?.mapNotNull { run ->
                run.safeObject()?.get("text")?.jsonPrimitive?.contentOrNull
            }
            ?.joinToString("")
            ?.takeIf { it.isNotBlank() }
            ?: obj["simpleText"]?.jsonPrimitive?.contentOrNull
    }
}
