package ca.ilianokokoro.umihi.music.core

import android.app.Application
import android.content.Context
import ca.ilianokokoro.umihi.music.Umihi
import ca.ilianokokoro.umihi.music.data.database.AppDatabase
import ca.ilianokokoro.umihi.music.data.datasources.PlaylistDataSource
import ca.ilianokokoro.umihi.music.data.datasources.SongDataSource
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import ca.ilianokokoro.umihi.music.data.repositories.DownloadRepository
import ca.ilianokokoro.umihi.music.data.repositories.LyricsRepository
import ca.ilianokokoro.umihi.music.data.repositories.PlaylistRepository
import ca.ilianokokoro.umihi.music.data.repositories.SongRepository

interface AppGraph {
    val database: AppDatabase
    val datastoreRepository: DatastoreRepository
    val playlistDataSource: PlaylistDataSource
    val songDataSource: SongDataSource
    val playlistRepository: PlaylistRepository
    val songRepository: SongRepository
    val downloadRepository: DownloadRepository
    val lyricsRepository: LyricsRepository
}

class AppContainer(private val application: Application) : AppGraph {
    override val database: AppDatabase by lazy { AppDatabase.getInstance(application) }
    override val datastoreRepository: DatastoreRepository by lazy { DatastoreRepository(application) }
    override val playlistDataSource: PlaylistDataSource by lazy { PlaylistDataSource() }
    override val songDataSource: SongDataSource by lazy { SongDataSource() }
    override val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepository(
            context = application,
            playlistDataSource = playlistDataSource,
            localPlaylistDataSource = database.playlistRepository(),
            localSongDataSource = database.songRepository(),
            historyDao = database.playbackHistoryDao(),
        )
    }
    override val songRepository: SongRepository by lazy {
        SongRepository(
            songDataSource = songDataSource,
            datastoreRepository = datastoreRepository,
            localSongDataSource = database.songRepository(),
        )
    }
    override val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(
            _appContext = application,
            localPlaylistRepository = database.playlistRepository(),
            localSongRepository = database.songRepository(),
        )
    }
    override val lyricsRepository: LyricsRepository by lazy {
        LyricsRepository(
            cachedLyricsDao = database.cachedLyricsDao(),
            datastoreRepository = datastoreRepository,
        )
    }
}

val Context.appContainer: AppGraph
    get() {
        val app = applicationContext
        return (app as? Umihi)?.container ?: AppContainer(app as Application)
    }
