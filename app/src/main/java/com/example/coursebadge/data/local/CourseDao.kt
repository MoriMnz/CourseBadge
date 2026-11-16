package com.example.coursebadge.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

// Requirement 1: DAO

// Room writes the implementation of this interface at build time (that is what
// KSP is for). Two kinds of methods here:
//
//  - getAllCourses() returns a Flow, which is what makes the app reactive. It
//    is not a one-time read: Room re-runs the query and emits a new list every
//    time the courses_table changes, so a refresh or an enrollment toggle
//    reaches the screen on its own, with nobody having to tell the UI to
//    reload.
//  - everything else is a suspend function, so the write happens off the main
//    thread. Room would throw at runtime if any of these ran on main.
//
// An abstract class rather than an interface, because cacheCatalog() at the
// bottom is a @Transaction method with a real body. Room handles that on an
// abstract class without depending on how Kotlin compiles interface defaults.
@Dao
abstract class CourseDao {

    @Query("SELECT * FROM courses_table ORDER BY courseCode")
    abstract fun getAllCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses_table WHERE id = :courseId")
    abstract suspend fun getCourse(courseId: String): CourseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(courses: List<CourseEntity>)

    @Query("UPDATE courses_table SET isEnrolled = :isEnrolled WHERE id = :courseId")
    abstract suspend fun updateEnrollment(courseId: String, isEnrolled: Boolean)

    @Query("UPDATE courses_table SET isPrereqSatisfied = :isSatisfied WHERE id = :courseId")
    abstract suspend fun updatePrereqSatisfied(courseId: String, isSatisfied: Boolean)

    // Turning the global override off unenrolls every course that was only
    // allowed because of it: anything with a prerequisite that the student
    // never marked as satisfied. Doing it as one UPDATE keeps the rule in a
    // single statement instead of a read-modify-write loop over the rows.
    @Query(
        """
        UPDATE courses_table
        SET isEnrolled = 0
        WHERE isEnrolled = 1
          AND prerequisite IS NOT NULL
          AND isPrereqSatisfied = 0
        """
    )
    abstract suspend fun unenrollCoursesMissingPrereqs()

    @Query("DELETE FROM courses_table WHERE id NOT IN (:idsToKeep)")
    abstract suspend fun deleteCoursesNotIn(idsToKeep: List<String>)

    @Query("DELETE FROM courses_table")
    abstract suspend fun deleteAll()

    /**
     * Writes a freshly downloaded catalog into the cache.
     *
     * A plain insertAll with OnConflictStrategy.REPLACE would be wrong here.
     * REPLACE deletes the old row and inserts the new one, and the new row
     * comes from the network, which has no idea what the student enrolled in,
     * so every refresh would silently wipe the enrollments. So the local flags
     * are read first and copied onto the incoming rows.
     *
     * Courses the server no longer offers are deleted, which is also what keeps
     * the credit tally honest: a dropped course can't stay enrolled.
     *
     * @Transaction makes the whole thing atomic. Without it the Flow would
     * briefly emit a half-written table and the list would flicker.
     */
    @Transaction
    open suspend fun cacheCatalog(remoteCourses: List<CourseEntity>) {
        if (remoteCourses.isEmpty()) {
            deleteAll()
            return
        }

        val existingFlags = remoteCourses.mapNotNull { incoming ->
            getCourse(incoming.id)?.let { cached ->
                cached.id to Pair(cached.isEnrolled, cached.isPrereqSatisfied)
            }
        }.toMap()

        val merged = remoteCourses.map { incoming ->
            val flags = existingFlags[incoming.id]
            if (flags == null) incoming
            else incoming.copy(isEnrolled = flags.first, isPrereqSatisfied = flags.second)
        }

        deleteCoursesNotIn(merged.map { it.id })
        insertAll(merged)
    }
}
