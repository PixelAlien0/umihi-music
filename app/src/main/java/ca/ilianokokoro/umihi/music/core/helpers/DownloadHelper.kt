package ca.ilianokokoro.umihi.music.core.helpers

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.UmihiHttpClient
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeDataExtractor
import ca.ilianokokoro.umihi.music.models.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okio.buffer
import okio.sink
import okio.source
import java.io.File
import java.io.IOException

object DownloadHelper {

    suspend fun downloadImage(context: Context, imageUrl: String, id: String): File? {
        return withContext(Dispatchers.IO) {
            try {
                val imageDir = UmihiHelper.getDownloadDirectory(
                    context,
                    Constants.Downloads.THUMBNAILS_FOLDER
                )

                val imageFile = File(imageDir, "${id}.jpg")

                if (imageFile.exists()) {
                    printd("Song Image $id was already downloaded")
                    return@withContext imageFile
                }

                val tempFile = File(imageDir, "$id.jpg.part")

                if (tempFile.exists()) {
                    tempFile.delete()
                }

                val request = Request.Builder()
                    .url(imageUrl)
                    .get()
                    .build()

                UmihiHttpClient.client
                    .newCall(request)
                    .execute()
                    .use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("HTTP ${response.code}: ${response.message}")
                        }

                        val body = response.body

                        body.byteStream().use { input ->
                            tempFile.sink().buffer().use { output ->
                                output.writeAll(input.source())
                            }
                        }
                    }

                if (!tempFile.renameTo(imageFile)) {
                    throw IOException("Failed to rename thumbnail temp file")
                }

                imageFile
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                printe(
                    tag = "PlaylistDownloadWorker",
                    message = "Error Downloading Thumbnail",
                    exception = e
                )
                null
            }
        }
    }

    private val AUDIO_EXTENSIONS = listOf("webm", "m4a", "ogg", "opus", "mp3")

    private fun resolveAudioFormat(contentType: String?, url: String): Pair<String, String> {
        val raw = (contentType ?: url.substringAfter("mime=", "").substringBefore("&")).lowercase()
        return when {
            "mp4" in raw || "m4a" in raw -> "m4a" to "audio/mp4"
            "opus" in raw -> "opus" to "audio/opus"
            "ogg" in raw || "vorbis" in raw -> "ogg" to "audio/ogg"
            "mpeg" in raw || "mp3" in raw -> "mp3" to "audio/mpeg"
            else -> "webm" to "audio/webm"
        }
    }

    private fun mimeTypeForPath(path: String): String {
        val ext = path.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "m4a", "mp4" -> "audio/mp4"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            else -> "audio/webm"
        }
    }

    suspend fun downloadAudio(
        context: Context,
        song: Song,
        retries: Int = Constants.YoutubeApi.RETRY_COUNT
    ): String? = withContext(Dispatchers.IO) {
        val userFolder = context.appContainer.datastoreRepository.getSettings().downloadLocation

        val audioDir = UmihiHelper.getDownloadDirectory(
            context,
            Constants.Downloads.AUDIO_FILES_FOLDER
        )

        val baseName = song.fileName
        val tempFile = File(audioDir, "${song.youtubeId}.part")

        val safDir: DocumentFile? = userFolder
            ?.let { runCatching { DocumentFile.fromTreeUri(context, it) }.getOrNull() }
            ?.takeIf { it.exists() && it.canWrite() }

        for (ext in AUDIO_EXTENSIONS) {
            val candidateName = "$baseName.$ext"
            if (safDir != null) {
                safDir.findFile(candidateName)?.let {
                    printd("Song file ${song.title} was already downloaded")
                    return@withContext it.uri.toString()
                }
            } else {
                val candidateFile = File(audioDir, candidateName)
                if (candidateFile.exists()) {
                    printd("Song file ${song.title} was already downloaded")
                    return@withContext candidateFile.absolutePath
                }
            }
        }

        val url = YoutubeDataExtractor.getSongPlayerUrl(context, song)

        var lastException: Exception? = null

        repeat(retries) { attempt ->
            try {
                if (tempFile.exists()) {
                    tempFile.delete()
                }

                val request = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=0-")
                    .build()

                var detectedContentType: String? = null
                UmihiHttpClient.downloadClient
                    .newCall(request)
                    .execute()
                    .use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("Failed to download audio: ${response.code}")
                        }

                        detectedContentType = response.header("Content-Type")
                        val body = response.body

                        body.byteStream().use { input ->
                            tempFile.sink().buffer().use { output ->
                                output.writeAll(input.source())
                            }
                        }
                    }

                val (extension, mimeType) = resolveAudioFormat(detectedContentType, url)
                val fileName = "$baseName.$extension"
                val outputFile = File(audioDir, fileName)

                val result: String = if (safDir != null) {
                    val target = safDir.findFile(fileName)
                        ?: safDir.createFile(mimeType, fileName)
                        ?: throw IOException("Failed to create file in download folder")

                    try {
                        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
                            tempFile.inputStream().use { input ->
                                input.copyTo(out)
                            }
                        } ?: throw IOException("Failed to open output stream")
                    } catch (e: Exception) {
                        target.delete()
                        throw e
                    }

                    tempFile.delete()
                    target.uri.toString()
                } else {
                    if (outputFile.exists()) {
                        outputFile.delete()
                    }
                    if (!tempFile.renameTo(outputFile)) {
                        throw IOException("Failed to rename temp audio file")
                    }
                    outputFile.absolutePath
                }

                return@withContext result
            } catch (e: CancellationException) {
                tempFile.delete()
                throw e
            } catch (e: Exception) {
                tempFile.delete()
                lastException = e

                if (attempt == retries - 1) {
                    throw e
                }
            }
        }

        printe(
            message = "Download failed for ${song.youtubeId}: ${lastException?.message}",
            exception = lastException
        )

        tempFile.delete()
        null
    }

    suspend fun moveExistingDownloads(
        context: Context,
        oldLocation: Uri?,
        newLocation: Uri?
    ): Boolean = withContext(Dispatchers.IO) {
        if (oldLocation == newLocation) {
            return@withContext true
        }

        var allSucceeded = true
        val songRepository = context.appContainer.database.songRepository()
        val downloadedSongs = songRepository.getDownloadedSongs()

        if (downloadedSongs.isNotEmpty()) {
            val newSafDir: DocumentFile? = newLocation
                ?.let { runCatching { DocumentFile.fromTreeUri(context, it) }.getOrNull() }
                ?.takeIf { it.exists() && it.canWrite() }

            for (song in downloadedSongs) {
                val audioPath = song.audioFilePath ?: continue
                try {
                    val newAudioPath =
                        FileHelper.moveFile(
                            context,
                            audioPath,
                            newSafDir,
                            mimeType = mimeTypeForPath(audioPath)
                        )
                    songRepository.updateAudioPath(song.youtubeId, newAudioPath)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    allSucceeded = false
                    printe(
                        message = "Failed to move audio file for ${song.title}: ${e.message}",
                        exception = e
                    )
                }
            }
        }

        FileHelper.releaseOldPermission(context, oldLocation)
        allSucceeded
    }


}