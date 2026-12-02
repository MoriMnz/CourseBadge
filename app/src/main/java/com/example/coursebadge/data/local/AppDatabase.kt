package com.example.coursebadge.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

// Requirement 1: the database itself

// Abstract class, Room generates the subclass (AppDatabase_Impl) at build time.
// exportSchema = false just means we are not writing the schema JSON to the
// repo, which is only needed when you have to write migrations later.
// version 2 as of HW6: CourseEntity gained photoPath and isCheckedIn. Adding a
// column changes the schema, so the version has to go up or Room throws
// IllegalStateException on the first open.
@Database(entities = [CourseEntity::class], version = 2, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun courseDao(): CourseDao

    companion object {

        // @Volatile means a write here is visible to every thread right away,
        // so a second thread can't keep reading a stale null and build a
        // second database.
        @Volatile
        private var INSTANCE: AppDatabase? = null

        // The double check (once outside the lock, once inside) is the standard
        // singleton pattern: the fast path doesn't pay for synchronization, and
        // the slow path can still only build one instance.
        //
        // Opening a database is expensive and two open handles on the same file
        // is a real problem, so there is exactly one for the whole app.
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    // applicationContext, not an Activity: the database outlives
                    // any screen, and holding an Activity here would leak it
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    // There are no migrations yet (version 1). If the schema
                    // changes later this throws away the cache and rebuilds it,
                    // which is safe precisely because this table is a cache:
                    // the catalog is re-downloaded on the next launch.
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private const val DATABASE_NAME = "nmsu_course_database"
    }
}
