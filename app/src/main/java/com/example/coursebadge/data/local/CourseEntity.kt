package com.example.coursebadge.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.coursebadge.model.Course

// Requirement 1: Room entity

// One row per course in the local cache. This is the database shape, the same
// way CourseDto is the network shape, and neither of them is what the UI uses:
// both get mapped to the domain Course. Keeping them separate means a change in
// the table (a new column, a rename) doesn't reach into the screens.
//
// The two Boolean columns at the bottom are the part that is NOT downloaded.
// The server only knows the catalog, the enrollment and the "prerequisite
// satisfied" flag belong to this student on this phone, so they live here and
// a refresh has to preserve them (see CourseDao.cacheCatalog).
@Entity(tableName = "courses_table")
data class CourseEntity(
    @PrimaryKey val id: String,
    val courseCode: String,
    val title: String,
    val credits: Int,
    val instructor: String,
    val prerequisite: String?,
    // Room can't store a List<String> in a column, so Converters below turns it
    // into a single string and back
    val tags: List<String>,
    val description: String,
    val schedule: String,
    val location: String,
    val instructorTitle: String,
    val instructorEmail: String,
    val instructorImageUrl: String,
    // Local-only state, never overwritten by the server
    val isEnrolled: Boolean = false,
    val isPrereqSatisfied: Boolean = false,
    // HW6: both of these are device state, so they belong in the same place as
    // the enrollment flags - written locally, preserved across a refresh, and
    // still there after the app is force-closed.
    //
    // photoPath is a file inside the app's own storage, not the Uri the photo
    // picker handed back. A picker Uri is a temporary grant that dies with the
    // process, so storing it would give a broken image on the next launch. The
    // ViewModel copies the picked image into filesDir and stores that path.
    val photoPath: String? = null,
    val isCheckedIn: Boolean = false
)

// Room stores primitives, so a List<String> needs a converter. The tags are
// short, fixed words like "Kotlin" or "Compose", so joining them with a
// character they never contain is enough and avoids pulling in a JSON library
// for one column.
class Converters {

    @TypeConverter
    fun fromTagList(tags: List<String>): String = tags.joinToString(TAG_SEPARATOR)

    @TypeConverter
    fun toTagList(stored: String): List<String> =
        if (stored.isEmpty()) emptyList() else stored.split(TAG_SEPARATOR)

    private companion object {
        const val TAG_SEPARATOR = "\u001F"
    }
}

// ---- mapping between the table and the domain model ----

// Entity -> domain. The UI never sees a CourseEntity, same rule as the DTOs.
fun CourseEntity.toDomain(): Course = Course(
    id = id,
    courseCode = courseCode,
    title = title,
    credits = credits,
    instructor = instructor,
    prerequisite = prerequisite,
    tags = tags,
    description = description,
    schedule = schedule,
    location = location,
    instructorTitle = instructorTitle,
    instructorEmail = instructorEmail,
    instructorImageUrl = instructorImageUrl
)

// Domain -> entity, used when a freshly downloaded catalog is written to the
// cache. The two local flags default to false here on purpose: the download
// knows nothing about them, and cacheCatalog() is what carries the existing
// values over.
fun Course.toEntity(): CourseEntity = CourseEntity(
    id = id,
    courseCode = courseCode,
    title = title,
    credits = credits,
    instructor = instructor,
    prerequisite = prerequisite,
    tags = tags,
    description = description,
    schedule = schedule,
    location = location,
    instructorTitle = instructorTitle,
    instructorEmail = instructorEmail,
    instructorImageUrl = instructorImageUrl
)
