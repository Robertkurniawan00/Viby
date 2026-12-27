package com.viby.music.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        OfflineTrackEntity::class,
        SearchHistoryEntity::class,
        GeneratedMixEntity::class,
        GeneratedMixTrackCrossRef::class
    ],
    version = 5,
    exportSchema = false
)
abstract class VibyDatabase : RoomDatabase() {
    abstract fun vibyDao(): VibyDao

    companion object {
        @Volatile
        private var INSTANCE: VibyDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN playCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS offline_tracks (
                        videoId TEXT NOT NULL PRIMARY KEY,
                        filePath TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        bitrateKbps INTEGER NOT NULL,
                        codecLabel TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        downloadedAt INTEGER NOT NULL,
                        FOREIGN KEY(videoId) REFERENCES tracks(videoId) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS search_history (
                        query TEXT NOT NULL PRIMARY KEY,
                        searchedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN customCoverPath TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS generated_mixes (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        subtitle TEXT NOT NULL,
                        description TEXT NOT NULL,
                        style TEXT NOT NULL,
                        primaryColorHex INTEGER NOT NULL,
                        secondaryColorHex INTEGER NOT NULL,
                        badgeLabel TEXT NOT NULL,
                        fridayCycleKey TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS generated_mix_tracks (
                        mixId TEXT NOT NULL,
                        videoId TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        PRIMARY KEY(mixId, videoId),
                        FOREIGN KEY(mixId) REFERENCES generated_mixes(id) ON DELETE CASCADE,
                        FOREIGN KEY(videoId) REFERENCES tracks(videoId) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_generated_mix_tracks_videoId ON generated_mix_tracks(videoId)"
                )
            }
        }

        fun getInstance(context: Context): VibyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VibyDatabase::class.java,
                    "viby_music.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
