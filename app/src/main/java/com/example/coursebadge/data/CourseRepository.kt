package com.example.coursebadge.data

import com.example.coursebadge.data.local.CourseDao
import com.example.coursebadge.data.local.toDomain
import com.example.coursebadge.data.local.toEntity
import com.example.coursebadge.model.Course
import com.example.coursebadge.network.ApiClient
import com.example.coursebadge.network.CourseApiService
import com.example.coursebadge.network.toDomain
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// What one emission of the local cache looks like: the catalog plus the two
// pieces of per-student state that are stored alongside it. The ViewModel
// copies these straight into CourseUiState, so the screens keep working with
// the same sets of ids they have used since HW2.
data class CachedCatalog(
    val courses: List<Course> = emptyList(),
    val enrolledCourseIds: Set<String> = emptySet(),
    val satisfiedPrereqIds: Set<String> = emptySet(),
    // HW6: course id -> absolute path of the attached verification photo
    val photoPaths: Map<String, String> = emptyMap(),
    val checkedInCourseIds: Set<String> = emptySet()
)

// Requirement 3: offline-first repository
//
// HW4 had one method, fetchCourses(), and the ViewModel displayed whatever it
// returned. That meant no network, no courses. HW5 splits it in two:
//
//   observeCourses()  - a Flow out of Room. This is the ONLY thing the UI ever
//                       reads, online or offline.
//   refreshCourses()  - downloads the catalog and writes it into Room. It
//                       returns Unit, not a list: the new data reaches the
//                       screen because Room re-emits, not because the caller
//                       passed it along.
//
// That is the whole offline-first idea. The database is the single source of
// truth and the network is just something that updates it, so a failed
// request leaves the last good catalog on screen instead of an empty list.
class CourseRepository(
    private val dao: CourseDao,
    private val api: CourseApiService = ApiClient.instance,
    private val simulatedLatencyMs: Long = DEMO_LATENCY_MS
) {

    // Requirement 4: the UI renders from this. Room emits once when it is
    // collected and again on every write to courses_table, so enrolling in a
    // course updates the list, the credit tally and the badge without the
    // ViewModel pushing anything.
    fun observeCourses(): Flow<CachedCatalog> = dao.getAllCourses().map { entities ->
        CachedCatalog(
            courses = entities.map { it.toDomain() },
            enrolledCourseIds = entities.filter { it.isEnrolled }.map { it.id }.toSet(),
            satisfiedPrereqIds = entities.filter { it.isPrereqSatisfied }.map { it.id }.toSet(),
            photoPaths = entities.mapNotNull { e -> e.photoPath?.let { e.id to it } }.toMap(),
            checkedInCourseIds = entities.filter { it.isCheckedIn }.map { it.id }.toSet()
        )
    }

    // Downloads the catalog and caches it. Still a suspend function and still
    // throws on failure, so the ViewModel's try/catch from HW4 is unchanged:
    // it catches the exception, shows the message, and whatever Room already
    // holds stays on the screen underneath.
    suspend fun refreshCourses() {
        if (simulatedLatencyMs > 0) {
            // delay() suspends the coroutine, it doesn't block the thread
            delay(simulatedLatencyMs)
        }
        // DTO -> domain -> entity. mapNotNull drops any course that came back
        // without an id, code or title instead of failing the whole catalog.
        val remote = api.fetchCourses().mapNotNull { it.toDomain()?.toEntity() }
        // cacheCatalog (not a bare insert) is what keeps the student's
        // enrollments across a refresh - see the comment on it in CourseDao
        dao.cacheCatalog(remote)
    }

    suspend fun setEnrolled(courseId: String, isEnrolled: Boolean) =
        dao.updateEnrollment(courseId, isEnrolled)

    suspend fun setPrereqSatisfied(courseId: String, isSatisfied: Boolean) =
        dao.updatePrereqSatisfied(courseId, isSatisfied)

    // Called when the global override switch is turned off
    suspend fun unenrollCoursesMissingPrereqs() = dao.unenrollCoursesMissingPrereqs()

    // HW6
    suspend fun setPhotoPath(courseId: String, photoPath: String?) =
        dao.updatePhotoPath(courseId, photoPath)

    suspend fun setCheckedIn(courseId: String, isCheckedIn: Boolean) =
        dao.updateCheckedIn(courseId, isCheckedIn)

    companion object {
        // GitHub answers in a few hundred ms, which is too fast to even see the
        // loading spinner. This small wait is only for the demo screenshots, it
        // should be set to 0 for a real release.
        const val DEMO_LATENCY_MS = 1_200L
    }
}
