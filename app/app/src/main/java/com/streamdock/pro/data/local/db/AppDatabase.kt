package com.streamdock.pro.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [WorkspaceEntity::class, ProfileEntity::class, ButtonEntity::class],
    version = 10,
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

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN showVoicemeeterVolumeDock INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profiles ADD COLUMN voicemeeterDockTarget TEXT NOT NULL DEFAULT 'STRIP0'")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN pinnedRowEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profiles ADD COLUMN autoReturnSeconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profiles ADD COLUMN autoReturnProfileId TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN doubleTapActionType TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN doubleTapActionValue TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN toggleStateEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE buttons ADD COLUMN toggleLabel TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN toggleColor TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN toggleIcon TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN toggleActionValue TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN colSpan INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE buttons ADD COLUMN rowSpan INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE buttons ADD COLUMN liveWidget TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN folderAutoReturnSec INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN customVolumeBarsJson TEXT")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN autoSwitchButtonIdsJson TEXT")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE buttons ADD COLUMN widgetKind TEXT NOT NULL DEFAULT 'button'")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialMin INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialMax INTEGER NOT NULL DEFAULT 100")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialStep INTEGER NOT NULL DEFAULT 5")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialValue INTEGER NOT NULL DEFAULT 50")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialUnit TEXT NOT NULL DEFAULT '%'")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialTarget TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialPressActionType TEXT")
                db.execSQL("ALTER TABLE buttons ADD COLUMN dialPressActionValue TEXT")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "stream_dock_database",
                )
                    .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
