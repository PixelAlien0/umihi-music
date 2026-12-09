package ca.ilianokokoro.umihi.music

import ca.ilianokokoro.umihi.music.core.managers.SleepTimerManager
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeAddToPlaylistParser
import ca.ilianokokoro.umihi.music.core.youtube.YoutubePlaylistListParser
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.UpdateChannel
import ca.ilianokokoro.umihi.music.models.Cookies
import ca.ilianokokoro.umihi.music.models.PlaylistType
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.models.enums.PlaylistDisplay
import ca.ilianokokoro.umihi.music.models.enums.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModularizationAndDiTest {

    @Test
    fun `extractAddToPlaylistOptions filters liked playlist create prompt and duplicates`() {
        val json = """
            {
              "contents": [{
                "addToPlaylistRenderer": {
                  "contents": [
                    {
                      "playlistAddToOptionRenderer": {
                        "playlistId": "VLLM",
                        "title": { "runs": [{ "text": "Liked Music" }] }
                      }
                    },
                    {
                      "playlistAddToOptionRenderer": {
                        "playlistId": "PL_NEW",
                        "title": { "runs": [{ "text": "Create new playlist" }] }
                      }
                    },
                    {
                      "playlistAddToOptionRenderer": {
                        "playlistId": "PL123",
                        "title": { "runs": [{ "text": "Road Trip" }] },
                        "subtitle": { "runs": [{ "text": "12 songs" }] },
                        "thumbnail": { "thumbnails": [{ "url": "https://img.example/123.jpg" }] }
                      }
                    },
                    {
                      "playlistAddToOptionRenderer": {
                        "playlistId": "PL123",
                        "title": { "runs": [{ "text": "Road Trip" }] }
                      }
                    }
                  ]
                }
              }]
            }
        """.trimIndent()

        val options = YoutubeAddToPlaylistParser.extractAddToPlaylistOptions(json)
        assertEquals(1, options.size)
        assertEquals("PL123", options[0].playlistId)
        assertEquals("Road Trip", options[0].title)
        assertEquals("12 songs", options[0].subtitle)
        assertEquals("https://img.example/123.jpg", options[0].thumbnailUrl)
    }

    @Test
    fun `extractCreatedPlaylist parses handlePlaylistCreationCommand`() {
        val json = """
            {
              "actions": [{
                "handlePlaylistCreationCommand": {
                  "createdPlaylist": {
                    "musicTwoRowItemRenderer": {
                      "title": { "runs": [{ "text": "Focus Beats" }] },
                      "navigationEndpoint": {
                        "browseEndpoint": { "browseId": "VLPL_FOCUS" }
                      },
                      "thumbnailRenderer": {
                        "musicThumbnailRenderer": {
                          "thumbnail": { "thumbnails": [{ "url": "https://img.example/focus.jpg" }] }
                        }
                      }
                    }
                  }
                }
              }]
            }
        """.trimIndent()

        val created = YoutubePlaylistListParser.extractCreatedPlaylist(json)
        assertNotNull(created)
        assertEquals("VLPL_FOCUS", created!!.id)
        assertEquals("Focus Beats", created.title)
        assertEquals("https://img.example/focus.jpg", created.coverHref)
        assertEquals(PlaylistType.CREATED_BY_USER, created.type)
    }

    @Test
    fun `extractPlaylists parses grid and library items and deduplicates VL prefix`() = runBlocking {
        val json = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "selected": true,
                      "content": {
                        "sectionListRenderer": {
                          "contents": [
                            {
                              "gridRenderer": {
                                "items": [
                                  {
                                    "musicTwoRowItemRenderer": {
                                      "navigationEndpoint": { "createPlaylistEndpoint": {} },
                                      "title": { "runs": [{ "text": "New playlist" }] },
                                      "thumbnailRenderer": { "thumbnails": [{ "url": "https://img.example/new.jpg" }] }
                                    }
                                  },
                                  {
                                    "musicTwoRowItemRenderer": {
                                      "navigationEndpoint": { "browseEndpoint": { "browseId": "VLPL1" } },
                                      "title": { "runs": [{ "text": "My User Playlist" }] },
                                      "subtitle": { "runs": [{ "text": "Playlist" }, { "text": " • " }, { "text": "24 songs" }] },
                                      "thumbnailRenderer": { "thumbnails": [{ "url": "https://img.example/p1.jpg" }] },
                                      "menu": {
                                        "menuRenderer": {
                                          "items": [{
                                            "menuNavigationItemRenderer": {
                                              "navigationEndpoint": { "playlistEditorEndpoint": {} }
                                            }
                                          }]
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            },
                            {
                              "musicLibraryRenderer": {
                                "contents": [
                                  {
                                    "musicLibraryItemRenderer": {
                                      "navigationEndpoint": { "browseEndpoint": { "browseId": "PL1" } },
                                      "title": { "runs": [{ "text": "Duplicate PL1" }] },
                                      "thumbnailRenderer": { "thumbnails": [{ "url": "https://img.example/dup.jpg" }] }
                                    }
                                  },
                                  {
                                    "musicLibraryItemRenderer": {
                                      "navigationEndpoint": { "browseEndpoint": { "browseId": "VLPL2" } },
                                      "title": { "runs": [{ "text": "Saved Album" }] },
                                      "thumbnailRenderer": { "thumbnails": [{ "url": "https://img.example/p2.jpg" }] },
                                      "menu": {
                                        "menuRenderer": {
                                          "items": [{
                                            "menuNavigationItemRenderer": {
                                              "icon": { "iconType": "LIBRARY_REMOVE" }
                                            }
                                          }]
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            }
                          ]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val dummySettings = UmihiSettings(
            updateChannel = UpdateChannel.Stable,
            updateChecking = false,
            cookies = Cookies(),
            dataSyncId = null,
            useSpecialLanguage = false,
            useAudioOffload = false,
            keepScreenOn = false,
            sendPlaybackData = false,
            downloadOnMetered = false,
            offlineMode = false,
            exoPlayerCacheSizeMB = 512,
            thumbnailCacheSizeMB = 64,
            appVolume = 100,
            themeMode = ThemeMode.SYSTEM,
            downloadLocation = null,
            playlistDisplay = PlaylistDisplay.CARD,
        )
        val playlists = YoutubePlaylistListParser.extractPlaylists(json, dummySettings)
        assertEquals(2, playlists.size)
        assertEquals("VLPL1", playlists[0].id)
        assertEquals(PlaylistType.CREATED_BY_USER, playlists[0].type)
        assertEquals(24, playlists[0].songCount)
        assertEquals("VLPL2", playlists[1].id)
        assertEquals(PlaylistType.SAVED, playlists[1].type)
    }

    @Test
    fun `SleepTimerManager countdown cancel and expiry behave correctly`() = runBlocking {
        var fakeNow = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val manager = SleepTimerManager(scope = scope, nowMs = { fakeNow })
            var expired = false

            manager.startTimer(minutes = 1) {
                expired = true
            }
            delay(60)
            assertEquals(60L, manager.sleepTimerRemainingSeconds.value)

            manager.cancel()
            assertNull(manager.sleepTimerRemainingSeconds.value)
            assertTrue(!expired)

            manager.startTimer(minutes = 1) {
                expired = true
            }
            delay(50)
            fakeNow = 60_000L
            delay(350)
            assertNull(manager.sleepTimerRemainingSeconds.value)
            assertTrue(expired)
        } finally {
            scope.cancel()
        }
    }
}
