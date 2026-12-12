package com.streamdock.pro.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [WorkspaceEntity::class, ProfileEntity::class, ButtonEntity::class],
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN showPcVolumeDock INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profiles ADD COLUMN showSpotifyVolumeDock INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE buttons ADD COLUMN requireConfirmation INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE buttons ADD COLUMN isPushToTalk INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE buttons ADD COLUMN longPressActionType TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN longPressActionValue TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN macroStepsJson TEXT")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "stream_dock_database",
                )
                    .addMigrations(MIGRATION_4_5)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
