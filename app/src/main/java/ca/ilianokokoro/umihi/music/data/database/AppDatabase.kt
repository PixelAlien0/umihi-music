package ca.ilianokokoro.umihi.music.data.database

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.events.DatabaseEvents
import ca.ilianokokoro.umihi.music.data.datasources.local.CachedLyricsDao
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalPlaylistDataSource
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalSongDataSource
import ca.ilianokokoro.umihi.music.data.datasources.local.PlaybackHistoryDao
import ca.ilianokokoro.umihi.music.data.datasources.local.SearchHistoryDao
import ca.ilianokokoro.umihi.music.data.datasources.local.VersionDataSource
import ca.ilianokokoro.umihi.music.models.CachedLyrics
import ca.ilianokokoro.umihi.music.models.PlaybackHistoryEntry
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.PlaylistSongCrossRef
import ca.ilianokokoro.umihi.music.models.SearchHistoryEntry
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.Version

@Database(
    entities = [
        Song::class,
        PlaylistInfo::class,
        PlaylistSongCrossRef::class,
        Version::class,
        PlaybackHistoryEntry::class,
        CachedLyrics::class,
        SearchHistoryEntry::class,
    ],
    version = Constants.Database.VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songRepository(): LocalSongDataSource
    abstract fun playlistRepository(): LocalPlaylistDataSource
    abstract fun versionRepository(): VersionDataSource
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun cachedLyricsDao(): CachedLyricsDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `${Constants.Database.HISTORY_TABLE}` (
                        `youtubeId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artists` TEXT NOT NULL,
                        `duration` TEXT NOT NULL,
                        `thumbnailHref` TEXT NOT NULL,
                        `isExplicit` INTEGER NOT NULL,
                        `playedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`youtubeId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `${Constants.Database.LYRICS_TABLE}` (
                        `youtubeId` TEXT NOT NULL,
                        `syncedLinesJson` TEXT NOT NULL,
                        `unsyncedLyrics` TEXT,
                        `offsetMs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`youtubeId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `${Constants.Database.SEARCH_HISTORY_TABLE}` (
                        `query` TEXT NOT NULL,
                        `searchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`query`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }

        suspend fun clearDownloads(context: Context) {
            val instance = getInstance(context)

            instance.songRepository().deleteAll()
            instance.playlistRepository().deleteAll()
        }

        private fun buildDatabase(context: Context) =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java, Constants.Database.NAME
            )
                .addMigrations(MIGRATION_15_16)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .addCallback(object : Callback() {
                    override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
                        super.onDestructiveMigration(db)
                        ContextCompat.getMainExecutor(context).execute {
                            DatabaseEvents.notifyDestructiveMigration()
                        }
                    }
                })
                .build()
    }
}