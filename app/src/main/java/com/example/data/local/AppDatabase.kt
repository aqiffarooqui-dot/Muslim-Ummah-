package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TasbihRecord::class,
        PrayerTrackerRecord::class,
        Bookmark::class,
        AppUser::class,
        QuranReadingPosition::class,
        QuranNote::class,
        HadithReadingPosition::class,
        HadithNote::class,
        KhatamProgress::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun muslimDao(): MuslimDao

    companion object {
        // Version 4 adds Firebase UID to AppUser. Preserve existing local profiles
        // and all other user data when upgrading from the previously shipped v3 DB.
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE app_users_new (
                        email TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        photoUrl TEXT NOT NULL,
                        isPremium INTEGER NOT NULL,
                        planType TEXT NOT NULL,
                        role TEXT NOT NULL,
                        registeredDate INTEGER NOT NULL,
                        expiresAt INTEGER,
                        notes TEXT NOT NULL,
                        uid TEXT NOT NULL,
                        PRIMARY KEY(email)
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    INSERT INTO app_users_new (
                        email, displayName, photoUrl, isPremium, planType, role,
                        registeredDate, expiresAt, notes, uid
                    )
                    SELECT
                        email, displayName, photoUrl, isPremium, planType, role,
                        registeredDate, expiresAt, notes, ''
                    FROM app_users
                    """.trimIndent()
                )
                database.execSQL("DROP TABLE app_users")
                database.execSQL("ALTER TABLE app_users_new RENAME TO app_users")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "muslim_ummah_db"
                ).addMigrations(MIGRATION_3_4).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
