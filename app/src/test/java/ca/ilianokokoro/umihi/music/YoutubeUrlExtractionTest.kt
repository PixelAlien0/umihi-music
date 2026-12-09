package ca.ilianokokoro.umihi.music

import ca.ilianokokoro.umihi.music.core.youtube.YoutubeDataExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeUrlExtractionTest {

    @Test
    fun extractYouTubeVideoId_handlesWatchLinks() {
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVMdQw4w9WgXcQ")
        )
    }

    @Test
    fun extractYouTubeVideoId_handlesShortAndPathLinks() {
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://www.youtube.com/v/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YoutubeDataExtractor.extractYouTubeVideoId("https://www.youtube.com/live/dQw4w9WgXcQ")
        )
    }

    @Test
    fun extractYouTubeVideoId_rejectsNonYoutubeHostsAndMissingIds() {
        assertNull(YoutubeDataExtractor.extractYouTubeVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YoutubeDataExtractor.extractYouTubeVideoId("https://notyoutube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YoutubeDataExtractor.extractYouTubeVideoId("https://www.youtube.com/playlist?list=PL123"))
        assertNull(YoutubeDataExtractor.extractYouTubeVideoId("not a url"))
    }

    @Test
    fun extractYouTubePlaylistId_handlesPlaylistAndWatchUrls() {
        assertEquals(
            "PL123456",
            YoutubeDataExtractor.extractYouTubePlaylistId("https://music.youtube.com/playlist?list=PL123456")
        )
        assertEquals(
            "PL123456",
            YoutubeDataExtractor.extractYouTubePlaylistId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123456")
        )
        assertNull(YoutubeDataExtractor.extractYouTubePlaylistId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YoutubeDataExtractor.extractYouTubePlaylistId("https://youtu.be/dQw4w9WgXcQ?list=PL123456"))
    }
}
