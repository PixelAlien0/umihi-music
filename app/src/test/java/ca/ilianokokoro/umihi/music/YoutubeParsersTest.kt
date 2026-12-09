package ca.ilianokokoro.umihi.music

import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.youtube.YoutubePlaylistParser
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeSearchParser
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeUrlParser
import ca.ilianokokoro.umihi.music.data.datasources.PlaylistDataSource
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeParsersTest {

    @Test
    fun `extractPlaylistMetadata supports responsive and editable header variants`() {
        val responsiveJson = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicResponsiveHeaderRenderer": {
                              "title": { "runs": [{ "text": "Late Night Mix" }] },
                              "thumbnail": {
                                "musicThumbnailRenderer": {
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://img.example/small.jpg" },
                                      { "url": "https://img.example/large.jpg" }
                                    ]
                                  }
                                }
                              }
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        assertEquals(
            "Late Night Mix" to "https://img.example/large.jpg",
            YoutubePlaylistParser.extractPlaylistMetadata(responsiveJson)
        )

        val editableJson = """
            {
              "header": {
                "musicEditablePlaylistDetailHeaderRenderer": {
                  "header": {
                    "musicDetailHeaderRenderer": {
                      "title": { "simpleText": "Custom Playlist" },
                      "thumbnail": {
                        "croppedSquareThumbnailRenderer": {
                          "thumbnail": {
                            "thumbnails": [{ "url": "https://img.example/custom.jpg" }]
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        assertEquals(
            "Custom Playlist" to "https://img.example/custom.jpg",
            YoutubePlaylistParser.extractPlaylistMetadata(editableJson)
        )
    }

    @Test
    fun `extractSong parses fields badges availability and setVideoId`() {
        val songJson = Json.parseToJsonElement(
            """
            {
              "musicResponsiveListItemRenderer": {
                "musicItemRendererDisplayPolicy": "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT",
                "thumbnail": {
                  "musicThumbnailRenderer": {
                    "thumbnail": {
                      "thumbnails": [
                        { "url": "https://img.example/60.jpg" },
                        { "url": "https://img.example/544.jpg" }
                      ]
                    }
                  }
                },
                "flexColumns": [
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": { "runs": [{ "text": "Midnight City" }] }
                    }
                  },
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": {
                        "runs": [
                          { "text": "M83" },
                          { "text": " • " },
                          { "text": "Hurry Up" },
                          { "text": " • " },
                          { "text": "4:03" }
                        ]
                      }
                    }
                  }
                ],
                "fixedColumns": [
                  {
                    "musicResponsiveListItemFixedColumnRenderer": {
                      "text": { "runs": [{ "text": "4:03" }] }
                    }
                  }
                ],
                "badges": [
                  {
                    "musicInlineBadgeRenderer": {
                      "icon": { "iconType": "MUSIC_EXPLICIT_BADGE" }
                    }
                  }
                ],
                "menu": {
                  "menuRenderer": {
                    "topLevelButtons": [
                      { "likeButtonRenderer": { "likeStatus": "LIKE" } }
                    ]
                  }
                },
                "playlistItemData": {
                  "videoId": "dX3k_QDnzHE",
                  "playlistSetVideoId": "SET_123"
                }
              }
            }
            """.trimIndent()
        )

        val song = YoutubePlaylistParser.extractSong(songJson)!!
        assertEquals("dX3k_QDnzHE", song.youtubeId)
        assertEquals("Midnight City", song.title)
        assertEquals("M83", song.artists)
        assertEquals("4:03", song.duration)
        assertEquals("https://img.example/544.jpg", song.thumbnailHref)
        assertTrue(song.isExplicit)
        assertEquals(true, song.isLiked)
        assertFalse(song.isAvailable)
        assertEquals("SET_123", song.setVideoId)
    }

    @Test
    fun `extractTrackCount handles formatted counts`() {
        val runs = Json.parseToJsonElement(
            """[
                {"text": "Playlist"},
                {"text": " • "},
                {"text": "1,234 songs"}
            ]"""
        ).jsonArray

        assertEquals(1234, YoutubePlaylistParser.extractTrackCount(runs))

        val missingRuns = Json.parseToJsonElement("""[{"text": "Playlist"}]""").jsonArray
        assertNull(YoutubePlaylistParser.extractTrackCount(missingRuns))
    }

    @Test
    fun `extractSearchResults extractPlaylistSearchResults and autocomplete parse shelves`() {
        val autocompleteJson = """
            {
              "contents": [{
                "searchSuggestionsSectionRenderer": {
                  "contents": [
                    { "searchSuggestionRenderer": { "suggestion": { "runs": [{ "text": "daft " }, { "text": "punk" }] } } },
                    { "searchSuggestionRenderer": { "suggestion": { "runs": [{ "text": "digital love" }] } } }
                  ]
                }
              }]
            }
        """.trimIndent()

        assertEquals(
            listOf("daft punk", "digital love"),
            YoutubeSearchParser.extractSearchAutocompleteResults(autocompleteJson)
        )

        val songSearchJson = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "selected": true,
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "thumbnail": { "thumbnails": [{ "url": "https://img.example/s.jpg" }] },
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "One More Time" }] } } },
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Daft Punk" }, { "text": " • " }, { "text": "5:20" }] } } }
                                  ],
                                  "playlistItemData": { "videoId": "FGBhQbmPwH8" }
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val searchSongs = YoutubeSearchParser.extractSearchResults(songSearchJson)
        assertEquals(1, searchSongs.size)
        assertEquals("FGBhQbmPwH8", searchSongs.first().youtubeId)
        assertEquals("One More Time", searchSongs.first().title)
        assertEquals("Daft Punk", searchSongs.first().artists)
        assertEquals("5:20", searchSongs.first().duration)

        val playlistSearchJson = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "selected": true,
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "navigationEndpoint": {
                                      "browseEndpoint": { "browseId": "VLPL123" }
                                    },
                                    "thumbnail": { "thumbnails": [{ "url": "https://img.example/pl.jpg" }] },
                                    "flexColumns": [{
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": { "runs": [{ "text": "Synthwave Essentials" }] }
                                      }
                                    }]
                                  }
                                },
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "flexColumns": []
                                  }
                                }
                              ]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val playlists = YoutubeSearchParser.extractPlaylistSearchResults(playlistSearchJson)
        assertEquals(1, playlists.size)
        assertEquals("VLPL123", playlists.first().id)
        assertEquals("Synthwave Essentials", playlists.first().title)
        assertEquals("https://img.example/pl.jpg", playlists.first().coverHref)
    }

    @Test
    fun `extractMixPage parses direct wrapper and continuation token`() {
        val mixJson = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "vid1",
                                        "title": { "runs": [{ "text": "Track One" }] },
                                        "longBylineText": { "runs": [{ "text": "Artist A • Album • 2024" }] },
                                        "lengthText": { "runs": [{ "text": "3:15" }] },
                                        "thumbnail": { "thumbnails": [{ "url": "https://img.example/1.jpg" }] }
                                      }
                                    },
                                    {
                                      "playlistPanelVideoWrapperRenderer": {
                                        "primaryRenderer": {
                                          "playlistPanelVideoRenderer": {
                                            "videoId": "vid2",
                                            "title": { "runs": [{ "text": "Track Two" }] },
                                            "longBylineText": { "runs": [{ "text": "Artist B" }] },
                                            "lengthText": { "runs": [{ "text": "2:45" }] },
                                            "unplayableText": { "runs": [{ "text": "Unavailable" }] },
                                            "thumbnail": { "thumbnails": [{ "url": "https://img.example/2.jpg" }] }
                                          }
                                        }
                                      }
                                    }
                                  ],
                                  "continuations": [
                                    { "nextRadioContinuationData": { "continuation": "CONT_TOKEN_99" } }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val mixPage = YoutubeSearchParser.extractMixPage(mixJson)
        assertEquals("CONT_TOKEN_99", mixPage.continuation)
        assertEquals(2, mixPage.songs.size)
        assertEquals("vid1", mixPage.songs[0].youtubeId)
        assertEquals("Artist A", mixPage.songs[0].artists)
        assertTrue(mixPage.songs[0].isAvailable)
        assertEquals("vid2", mixPage.songs[1].youtubeId)
        assertFalse(mixPage.songs[1].isAvailable)
    }

    @Test
    fun `getBestThumbnailUrl selects last non-blank thumbnail`() {
        val elem = Json.parseToJsonElement(
            """
            {
              "thumbnails": [
                { "url": "https://img.example/60.jpg" },
                { "url": "https://img.example/120.jpg" },
                { "url": "" }
              ]
            }
            """.trimIndent()
        )
        assertEquals("https://img.example/120.jpg", YoutubeUrlParser.getBestThumbnailUrl(elem))
    }

    @Test
    fun `normalizeBrowseId preserves album and special IDs and prefixes playlists`() {
        assertEquals("MPREb_abc123", PlaylistDataSource.normalizeBrowseId("MPREb_abc123"))
        assertEquals("VLPL123", PlaylistDataSource.normalizeBrowseId("VLPL123"))
        assertEquals("VLPL123", PlaylistDataSource.normalizeBrowseId("PL123"))
        assertEquals("VLOLAK5uy_xyz", PlaylistDataSource.normalizeBrowseId("OLAK5uy_xyz"))
        assertEquals("FEmusic_liked_playlists", PlaylistDataSource.normalizeBrowseId("FEmusic_liked_playlists"))
        assertEquals(
            Constants.Downloads.DOWNLOADED_PLAYLIST_ID,
            PlaylistDataSource.normalizeBrowseId(Constants.Downloads.DOWNLOADED_PLAYLIST_ID)
        )
    }

    @Test
    fun `extractSongList parses two-column album musicShelf with missing thumbnails and fallback artists`() = runBlocking {
        val albumJson = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicResponsiveHeaderRenderer": {
                              "title": { "runs": [{ "text": "Discovery" }] },
                              "straplineTextOne": { "runs": [{ "text": "Daft Punk" }] },
                              "thumbnail": {
                                "musicThumbnailRenderer": {
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://img.example/album_small.jpg" },
                                      { "url": "https://img.example/album_large.jpg" }
                                    ]
                                  }
                                }
                              }
                            }
                          }]
                        }
                      }
                    }
                  }],
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [{
                        "musicShelfRenderer": {
                          "contents": [
                            {
                              "musicResponsiveListItemRenderer": {
                                "flexColumns": [
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "One More Time" }] } } },
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "12M plays" }] } } }
                                ],
                                "fixedColumns": [
                                  { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "5:20" }] } } }
                                ],
                                "playlistItemData": { "videoId": "FGBhQbmPwH8" }
                              }
                            },
                            {
                              "musicResponsiveListItemRenderer": {
                                "flexColumns": [
                                  {
                                    "musicResponsiveListItemFlexColumnRenderer": {
                                      "text": {
                                        "runs": [{
                                          "text": "Digital Love",
                                          "navigationEndpoint": { "watchEndpoint": { "videoId": "QOngRDVt2rM" } }
                                        }]
                                      }
                                    }
                                  },
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [] } } }
                                ],
                                "fixedColumns": [
                                  { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "4:58" }] } } }
                                ]
                              }
                            },
                            {
                              "musicResponsiveListItemRenderer": {
                                "flexColumns": [
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Harder Better" }] } } },
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Daft Punk feat. Guest" }] } } }
                                ],
                                "fixedColumns": [
                                  { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "3:44" }] } } }
                                ],
                                "playlistItemData": { "videoId": "gAjR4_CbPpQ" }
                              }
                            }
                          ]
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val songs = YoutubePlaylistParser.extractSongList(albumJson, UmihiSettings.default())
        assertEquals(3, songs.size)

        assertEquals("FGBhQbmPwH8", songs[0].youtubeId)
        assertEquals("One More Time", songs[0].title)
        assertEquals("Daft Punk", songs[0].artists)
        assertEquals("5:20", songs[0].duration)
        assertEquals("https://img.example/album_large.jpg", songs[0].thumbnailHref)

        assertEquals("QOngRDVt2rM", songs[1].youtubeId)
        assertEquals("Digital Love", songs[1].title)
        assertEquals("Daft Punk", songs[1].artists)
        assertEquals("4:58", songs[1].duration)
        assertEquals("https://img.example/album_large.jpg", songs[1].thumbnailHref)

        assertEquals("gAjR4_CbPpQ", songs[2].youtubeId)
        assertEquals("Daft Punk feat. Guest", songs[2].artists)
        assertEquals("https://img.example/album_large.jpg", songs[2].thumbnailHref)
    }

    @Test
    fun `extractSongList parses single-column album with musicDetailHeaderRenderer`() = runBlocking {
        val singleColumnAlbumJson = """
            {
              "header": {
                "musicDetailHeaderRenderer": {
                  "title": { "runs": [{ "text": "Random Access Memories" }] },
                  "subtitle": {
                    "runs": [
                      { "text": "Album" },
                      { "text": " • " },
                      { "text": "Daft Punk", "navigationEndpoint": { "browseEndpoint": { "browseId": "UCartist123" } } },
                      { "text": " • " },
                      { "text": "2013" }
                    ]
                  },
                  "thumbnail": {
                    "croppedSquareThumbnailRenderer": {
                      "thumbnail": {
                        "thumbnails": [{ "url": "https://img.example/ram.jpg" }]
                      }
                    }
                  }
                }
              },
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Give Life Back to Music" }] } } }
                                  ],
                                  "fixedColumns": [
                                    { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "4:35" }] } } }
                                  ],
                                  "playlistItemData": { "videoId": "IluRBvnYMoY" }
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val songs = YoutubePlaylistParser.extractSongList(singleColumnAlbumJson, UmihiSettings.default())
        assertEquals(1, songs.size)
        assertEquals("IluRBvnYMoY", songs[0].youtubeId)
        assertEquals("Give Life Back to Music", songs[0].title)
        assertEquals("Daft Punk", songs[0].artists)
        assertEquals("4:35", songs[0].duration)
        assertEquals("https://img.example/ram.jpg", songs[0].thumbnailHref)
    }
}
