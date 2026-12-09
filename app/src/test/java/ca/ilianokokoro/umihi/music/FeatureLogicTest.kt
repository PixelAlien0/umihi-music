package ca.ilianokokoro.umihi.music

import ca.ilianokokoro.umihi.music.core.helpers.BackupHelper
import ca.ilianokokoro.umihi.music.core.helpers.UmihiBackup
import ca.ilianokokoro.umihi.music.core.helpers.UmihiBackupSettings
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeDataExtractor
import ca.ilianokokoro.umihi.music.models.PlaybackHistoryEntry
import ca.ilianokokoro.umihi.music.models.Playlist
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.PlaylistType
import ca.ilianokokoro.umihi.music.models.SearchHistoryEntry
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.enums.PlaylistSortOrder
import ca.ilianokokoro.umihi.music.models.lyrics.Lyrics
import ca.ilianokokoro.umihi.music.models.lyrics.SyncedLine
import org.junit.Assert.assertEquals
import org.junit.Test

class FeatureLogicTest {

    @Test
    fun playlistSortOrder_sortsAllVariantsCorrectly() {
        val songA = Song(youtubeId = "1", title = "Beta", artists = "Zed", duration = "3:00")
        val songB = Song(youtubeId = "2", title = "Alpha", artists = "Amy", duration = "1:30")
        val songC = Song(youtubeId = "3", title = "Gamma", artists = "Mid", duration = "")
        val input = listOf(songA, songB, songC)

        assertEquals(listOf(songA, songB, songC), PlaylistSortOrder.DEFAULT.sort(input))
        assertEquals(listOf(songB, songA, songC), PlaylistSortOrder.TITLE_ASC.sort(input))
        assertEquals(listOf(songB, songC, songA), PlaylistSortOrder.ARTIST_ASC.sort(input))
        assertEquals(listOf(songB, songA, songC), PlaylistSortOrder.DURATION_ASC.sort(input))
        assertEquals(listOf(songA, songB, songC), PlaylistSortOrder.DURATION_DESC.sort(input))
    }

    @Test
    fun selectAudioFormatByBitrate_respectsCapAndFallsBackToLowest() {
        val formats = listOf(48_000, 128_000, 256_000)

        assertEquals(
            256_000,
            YoutubeDataExtractor.selectAudioFormatByBitrate(formats, { it }, maxBitrateBps = null)
        )
        assertEquals(
            128_000,
            YoutubeDataExtractor.selectAudioFormatByBitrate(formats, { it }, maxBitrateBps = 128_000)
        )
        assertEquals(
            48_000,
            YoutubeDataExtractor.selectAudioFormatByBitrate(formats, { it }, maxBitrateBps = 64_000)
        )
        assertEquals(
            48_000,
            YoutubeDataExtractor.selectAudioFormatByBitrate(formats, { it }, maxBitrateBps = 32_000)
        )
    }

    @Test
    fun lyrics_offsetAndPlainText_workCorrectly() {
        val synced = Lyrics(
            lines = listOf(
                SyncedLine(timeMs = 1_000L, text = "Line 1"),
                SyncedLine(timeMs = 3_000L, text = "Line 2"),
                SyncedLine(timeMs = 5_000L, text = "Line 3"),
            ),
            unsyncedLyrics = null,
            offsetMs = 1_500L,
        )

        assertEquals(0, synced.indexOfCurrentLine(0L))
        assertEquals(1, synced.indexOfCurrentLine(2_000L))
        assertEquals(2, synced.indexOfCurrentLine(4_000L))
        assertEquals("Line 1\nLine 2\nLine 3", synced.toPlainText())

        val plain = Lyrics(lines = emptyList(), unsyncedLyrics = "Hello\nWorld")
        assertEquals("Hello\nWorld", plain.toPlainText())
    }

    @Test
    fun backupHelper_roundTripsJson() {
        val original = UmihiBackup(
            version = 1,
            exportedAt = 123456789L,
            settings = UmihiBackupSettings(
                themeMode = "DARK",
                audioQuality = "HIGH",
                skipSilence = true,
                useAudioOffload = false,
                keepScreenOn = true,
                sendPlaybackData = false,
                downloadOnMetered = true,
                offlineMode = false,
                autoSyncDownloads = true,
                exoPlayerCacheSizeMB = 500,
                thumbnailCacheSizeMB = 60,
                appVolume = 120,
                playlistDisplay = "LIST",
            ),
            localPlaylists = listOf(
                Playlist(
                    info = PlaylistInfo(
                        id = "local_1",
                        title = "Chill",
                        type = PlaylistType.LOCAL,
                    ),
                    songs = listOf(Song(youtubeId = "abc", title = "Song", artists = "Artist"))
                )
            ),
            playbackHistory = listOf(
                PlaybackHistoryEntry(
                    youtubeId = "abc",
                    title = "Song",
                    artists = "Artist",
                    duration = "3:10",
                    thumbnailHref = "https://example.com/a.jpg",
                    playedAt = 999L,
                )
            ),
            searchHistory = listOf(SearchHistoryEntry(query = "lofi", searchedAt = 888L)),
        )

        val encoded = BackupHelper.encodeBackup(original)
        val decoded = BackupHelper.decodeBackup(encoded)
        assertEquals(original, decoded)
    }
}
