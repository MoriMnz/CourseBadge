package com.example.coursebadge.viewmodel

import com.example.coursebadge.data.CourseRepository
import com.example.coursebadge.data.local.CourseDao
import com.example.coursebadge.data.local.CourseEntity
import com.example.coursebadge.data.preferences.UserPreferences
import com.example.coursebadge.data.preferences.UserPreferencesRepository
import com.example.coursebadge.network.CourseApiService
import com.example.coursebadge.network.CourseDto
import com.example.coursebadge.network.InstructorDto
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class CourseViewModelTest {

    // One scheduler and two dispatchers, "main" is used instead of
    // Dispatchers.Main and "io" instead of Dispatchers.IO, that way the test can
    // check which one the network call actually ran on.
    private val scheduler = TestCoroutineScheduler()
    private val mainDispatcher = StandardTestDispatcher(scheduler, name = "main")
    private val ioDispatcher = StandardTestDispatcher(scheduler, name = "io")

    private lateinit var api: FakeCourseApi
    private lateinit var dao: FakeCourseDao
    private lateinit var prefs: FakeUserPreferencesRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        api = FakeCourseApi()
        dao = FakeCourseDao()
        prefs = FakeUserPreferencesRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = CourseViewModel(
        repository = CourseRepository(dao = dao, api = api, simulatedLatencyMs = 0),
        userPreferences = prefs,
        ioDispatcher = ioDispatcher
    )

    @Test
    fun `a centered spinner shows whenever isLoading is true`() = runTest(scheduler) {
        api.responder = {
            delay(1_000)
            listOf(courseDto("et101"))
        }
        val vm = createViewModel()

        // First load, nothing is cached yet so it shows the full screen spinner
        runCurrent()
        assertTrue(vm.uiState.value.showFullScreenLoading)
        assertFalse(vm.uiState.value.showLoadingOverlay)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.showFullScreenLoading)
        assertFalse(vm.uiState.value.showLoadingOverlay)

        // Refresh, the courses stay on the screen and the spinner goes on top of them
        vm.loadCourses()
        runCurrent()
        val refreshing = vm.uiState.value
        assertTrue(refreshing.isLoading)
        assertTrue(refreshing.showLoadingOverlay)
        assertFalse(refreshing.showFullScreenLoading)
        assertEquals(1, refreshing.courses.size)

        advanceUntilIdle()
        assertFalse(vm.uiState.value.showLoadingOverlay)
    }

    @Test
    fun `shows loading while the request runs then the courses`() = runTest(scheduler) {
        api.responder = {
            delay(1_000)
            listOf(courseDto("et101"), courseDto("et483"))
        }
        val vm = createViewModel()

        runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.showFullScreenLoading)

        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(listOf("et101", "et483"), state.courses.map { it.id })
    }

    @Test
    fun `network call runs on the IO dispatcher, not main`() = runTest(scheduler) {
        createViewModel()
        advanceUntilIdle()

        assertSame(ioDispatcher, api.lastDispatcher)
    }

    @Test
    fun `offline error shows a friendly message and stops loading`() = runTest(scheduler) {
        api.responder = { throw UnknownHostException("raw.githubusercontent.com") }
        val vm = createViewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse("finally must turn the spinner off", state.isLoading)
        assertTrue(state.errorMessage!!.startsWith("No internet connection"))
        assertTrue(state.showFullScreenError)
        assertFalse(state.showErrorSnackbar)
    }

    @Test
    fun `timeout and http errors get their own messages`() = runTest(scheduler) {
        api.responder = { throw SocketTimeoutException("timeout") }
        val vm = createViewModel()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage!!.contains("too long"))

        api.responder = {
            throw HttpException(Response.error<Any>(404, "".toResponseBody(null)))
        }
        vm.loadCourses()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage!!.contains("HTTP 404"))
    }

    @Test
    fun `retry after an error clears it and loads the courses`() = runTest(scheduler) {
        api.responder = { throw UnknownHostException() }
        val vm = createViewModel()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.showFullScreenError)

        api.responder = { listOf(courseDto("et101")) }
        vm.loadCourses()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.errorMessage)
        assertEquals(1, state.courses.size)
        assertEquals(2, api.calls)
    }

    @Test
    fun `retry while a request is running does not start a second one`() = runTest(scheduler) {
        api.responder = {
            delay(1_000)
            listOf(courseDto("et101"))
        }
        val vm = createViewModel()
        runCurrent()

        vm.loadCourses()
        vm.loadCourses()
        advanceUntilIdle()

        assertEquals(1, api.calls)
    }

    @Test
    fun `failed refresh keeps the old courses and uses the snackbar`() = runTest(scheduler) {
        api.responder = { listOf(courseDto("et101"), courseDto("et483")) }
        val vm = createViewModel()
        advanceUntilIdle()

        api.responder = { throw UnknownHostException() }
        vm.loadCourses()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(2, state.courses.size)
        assertTrue(state.showErrorSnackbar)
        assertFalse(state.showFullScreenError)

        vm.onErrorMessageShown()
        runCurrent()
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun `enrollment survives a refresh and drops removed courses`() = runTest(scheduler) {
        api.responder = {
            listOf(courseDto("et101"), courseDto("et310"), courseDto("cs272", credits = 4))
        }
        val vm = createViewModel()
        advanceUntilIdle()
        vm.toggleCourseEnrollment("et101")
        vm.toggleCourseEnrollment("cs272")
        advanceUntilIdle()
        assertEquals(7, vm.uiState.value.totalCredits)

        // The server stops offering cs272
        api.responder = { listOf(courseDto("et101"), courseDto("et310")) }
        vm.loadCourses()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(setOf("et101"), state.enrolledCourseIds)
        assertEquals(3, state.totalCredits)
    }

    @Test
    fun `search still filters the downloaded courses`() = runTest(scheduler) {
        api.responder = {
            listOf(courseDto("et483", code = "E T 483"), courseDto("et101", code = "E T 101"))
        }
        val vm = createViewModel()
        advanceUntilIdle()

        vm.onSearchQueryChanged("ET483")
        advanceUntilIdle()

        assertEquals(listOf("et483"), vm.uiState.value.visibleCourses.map { it.id })
    }

    // ---- HW6 Requirement 2.1: enrollment toggles and search filtering ----

    @Test
    fun `enrollment toggles on and off and the credit tally follows`() = runTest(scheduler) {
        api.responder = {
            listOf(courseDto("et101", credits = 3), courseDto("et310", credits = 4))
        }
        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.totalCredits)

        vm.toggleCourseEnrollment("et101")
        advanceUntilIdle()
        assertEquals(setOf("et101"), vm.uiState.value.enrolledCourseIds)
        assertEquals(3, vm.uiState.value.totalCredits)

        vm.toggleCourseEnrollment("et310")
        advanceUntilIdle()
        assertEquals(7, vm.uiState.value.totalCredits)

        // The same call toggles back off
        vm.toggleCourseEnrollment("et101")
        advanceUntilIdle()
        assertEquals(setOf("et310"), vm.uiState.value.enrolledCourseIds)
        assertEquals(4, vm.uiState.value.totalCredits)
    }

    @Test
    fun `enrolling is blocked while a prerequisite is missing`() = runTest(scheduler) {
        api.responder = { listOf(courseDto("et483", prerequisite = "E T 382")) }
        val vm = createViewModel()
        advanceUntilIdle()

        val course = vm.uiState.value.courses.single()
        assertFalse(vm.uiState.value.canEnroll(course))

        vm.toggleCourseEnrollment("et483")
        advanceUntilIdle()
        // The guard lives in the ViewModel, not only on the disabled button,
        // so calling it directly still must not enroll
        assertTrue(vm.uiState.value.enrolledCourseIds.isEmpty())

        vm.togglePrerequisiteStatus("et483")
        advanceUntilIdle()
        vm.toggleCourseEnrollment("et483")
        advanceUntilIdle()
        assertEquals(setOf("et483"), vm.uiState.value.enrolledCourseIds)
    }

    @Test
    fun `search filters by title and by course code, case insensitively`() = runTest(scheduler) {
        api.responder = {
            listOf(
                courseDto("et483", code = "E T 483", title = "Mobile App Programming"),
                courseDto("et555", code = "E T 555", title = "Virtualization"),
                courseDto("et101", code = "E T 101", title = "Intro to Engineering")
            )
        }
        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.visibleCourses.size)

        vm.onSearchQueryChanged("mobile")
        advanceUntilIdle()
        assertEquals(listOf("et483"), vm.uiState.value.visibleCourses.map { it.id })

        vm.onSearchQueryChanged("ET555")
        advanceUntilIdle()
        assertEquals(listOf("et555"), vm.uiState.value.visibleCourses.map { it.id })

        // Filtering changes what is shown, never what is enrolled
        vm.onSearchQueryChanged("")
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.visibleCourses.size)
    }

    @Test
    fun `filtering the list does not change the credit tally`() = runTest(scheduler) {
        api.responder = {
            listOf(courseDto("et101", credits = 3), courseDto("et310", credits = 4))
        }
        val vm = createViewModel()
        advanceUntilIdle()
        vm.toggleCourseEnrollment("et101")
        vm.toggleCourseEnrollment("et310")
        advanceUntilIdle()
        assertEquals(7, vm.uiState.value.totalCredits)

        vm.onSearchQueryChanged("et101")
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.visibleCourses.size)
        // totalCredits is computed from the full catalog, not the filtered list
        assertEquals(7, vm.uiState.value.totalCredits)
    }

    // ---- HW5: offline-first and persistence ----

    @Test
    fun `cached courses render when the very first request fails offline`() = runTest(scheduler) {
        // A previous run of the app already filled the cache
        dao.seed(entity("et101"), entity("et483"))
        api.responder = { throw UnknownHostException() }

        val vm = createViewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        // This is the whole point of offline-first: the request failed, but the
        // UI reads from Room, so the courses are still there
        assertEquals(2, state.courses.size)
        assertFalse(state.showFullScreenError)
        assertTrue(state.showErrorSnackbar)
    }

    @Test
    fun `the UI reads from Room, not from the network response`() = runTest(scheduler) {
        api.responder = { listOf(courseDto("et101")) }
        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.courses.size)

        // Nothing calls the ViewModel here. A write straight into the database
        // has to reach the screen on its own, through the Flow.
        dao.seed(entity("et101"), entity("et483"), entity("et310"))
        advanceUntilIdle()

        assertEquals(3, vm.uiState.value.courses.size)
    }

    @Test
    fun `enrollment is written to the database, not just to memory`() = runTest(scheduler) {
        api.responder = { listOf(courseDto("et101")) }
        val vm = createViewModel()
        advanceUntilIdle()

        vm.toggleCourseEnrollment("et101")
        advanceUntilIdle()

        assertTrue(dao.rowsNow().single { it.id == "et101" }.isEnrolled)
        assertEquals(setOf("et101"), vm.uiState.value.enrolledCourseIds)
    }

    @Test
    fun `the saved search query is restored at startup`() = runTest(scheduler) {
        prefs.current.value = UserPreferences(searchQuery = "virtual")
        api.responder = {
            listOf(courseDto("et555", title = "Virtualization"), courseDto("et101"))
        }

        val vm = createViewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("virtual", state.searchQuery)
        assertEquals(listOf("et555"), state.visibleCourses.map { it.id })
    }

    @Test
    fun `the override switch is persisted and restored`() = runTest(scheduler) {
        api.responder = { listOf(courseDto("et483", prerequisite = "E T 382")) }
        val vm = createViewModel()
        advanceUntilIdle()

        vm.togglePrerequisiteBypass(true)
        advanceUntilIdle()

        assertTrue("the switch must be written to DataStore", prefs.current.value.overridePrereqs)
        assertTrue(vm.uiState.value.overridePrereqs)

        // A new ViewModel is what a cold start looks like: the stored
        // preference has to come back on its own
        val restarted = createViewModel()
        advanceUntilIdle()
        assertTrue(restarted.uiState.value.overridePrereqs)
    }

    @Test
    fun `turning the override off unenrolls the courses that needed it`() = runTest(scheduler) {
        api.responder = {
            listOf(
                courseDto("et101"),                                  // no prerequisite
                courseDto("et483", prerequisite = "E T 382"),        // needs the override
                courseDto("et362", prerequisite = "E T 182")         // marked satisfied below
            )
        }
        val vm = createViewModel()
        advanceUntilIdle()

        vm.togglePrerequisiteBypass(true)
        advanceUntilIdle()
        vm.togglePrerequisiteStatus("et362")
        advanceUntilIdle()
        listOf("et101", "et483", "et362").forEach { vm.toggleCourseEnrollment(it) }
        advanceUntilIdle()
        assertEquals(setOf("et101", "et483", "et362"), vm.uiState.value.enrolledCourseIds)

        vm.togglePrerequisiteBypass(false)
        advanceUntilIdle()

        // et483 was only allowed by the override, so it goes. et101 has no
        // prerequisite and et362 was marked satisfied, so both stay.
        assertEquals(setOf("et101", "et362"), vm.uiState.value.enrolledCourseIds)
    }

    // Fake Retrofit service with no network. It records how many times it was
    // called and which dispatcher the call ran on.
    private class FakeCourseApi : CourseApiService {
        var responder: suspend () -> List<CourseDto> = { listOf(courseDto("et101")) }
        var calls = 0
        var lastDispatcher: ContinuationInterceptor? = null

        override suspend fun fetchCourses(): List<CourseDto> {
            calls++
            lastDispatcher = currentCoroutineContext()[ContinuationInterceptor]
            return responder()
        }
    }

    // In-memory stand-in for Room. The rows live in a MutableStateFlow, so
    // getAllCourses() behaves like the real thing and re-emits after a write.
    // cacheCatalog() is not overridden on purpose: it has a real body in
    // CourseDao, so these tests exercise the actual merge logic.
    private class FakeCourseDao : CourseDao() {
        private val rows = MutableStateFlow<List<CourseEntity>>(emptyList())

        fun seed(vararg entities: CourseEntity) {
            rows.value = entities.toList()
        }

        fun rowsNow(): List<CourseEntity> = rows.value

        override fun getAllCourses(): Flow<List<CourseEntity>> =
            rows.map { list -> list.sortedBy { it.courseCode } }

        override suspend fun getCourse(courseId: String): CourseEntity? =
            rows.value.find { it.id == courseId }

        override suspend fun insertAll(courses: List<CourseEntity>) {
            val incoming = courses.associateBy { it.id }
            rows.value = rows.value.filterNot { it.id in incoming } + courses
        }

        override suspend fun updateEnrollment(courseId: String, isEnrolled: Boolean) {
            rows.value = rows.value.map {
                if (it.id == courseId) it.copy(isEnrolled = isEnrolled) else it
            }
        }

        override suspend fun updatePrereqSatisfied(courseId: String, isSatisfied: Boolean) {
            rows.value = rows.value.map {
                if (it.id == courseId) it.copy(isPrereqSatisfied = isSatisfied) else it
            }
        }

        override suspend fun updatePhotoPath(courseId: String, photoPath: String?) {
            rows.value = rows.value.map {
                if (it.id == courseId) it.copy(photoPath = photoPath) else it
            }
        }

        override suspend fun updateCheckedIn(courseId: String, isCheckedIn: Boolean) {
            rows.value = rows.value.map {
                if (it.id == courseId) it.copy(isCheckedIn = isCheckedIn) else it
            }
        }

        override suspend fun unenrollCoursesMissingPrereqs() {
            rows.value = rows.value.map {
                if (it.isEnrolled && it.prerequisite != null && !it.isPrereqSatisfied) {
                    it.copy(isEnrolled = false)
                } else {
                    it
                }
            }
        }

        override suspend fun deleteCoursesNotIn(idsToKeep: List<String>) {
            rows.value = rows.value.filter { it.id in idsToKeep }
        }

        override suspend fun deleteAll() {
            rows.value = emptyList()
        }
    }

    private class FakeUserPreferencesRepository : UserPreferencesRepository {
        val current = MutableStateFlow(UserPreferences())

        override val preferences: Flow<UserPreferences> = current

        override suspend fun setOverridePrereqs(enabled: Boolean) {
            current.value = current.value.copy(overridePrereqs = enabled)
        }

        override suspend fun setSearchQuery(query: String) {
            current.value = current.value.copy(searchQuery = query)
        }
    }

    private companion object {
        fun courseDto(
            id: String,
            code: String = id.uppercase(),
            credits: Int = 3,
            prerequisite: String? = null,
            title: String = "Course $id"
        ) = CourseDto(
            id = id,
            courseCode = code,
            title = title,
            creditHours = credits,
            prerequisite = prerequisite,
            tags = listOf("Tag"),
            description = "",
            schedule = "",
            location = "",
            instructor = InstructorDto("Prof", "Title", "p@nmsu.edu", "")
        )

        fun entity(
            id: String,
            code: String = id.uppercase(),
            credits: Int = 3,
            prerequisite: String? = null,
            isEnrolled: Boolean = false,
            isPrereqSatisfied: Boolean = false
        ) = CourseEntity(
            id = id,
            courseCode = code,
            title = "Course $id",
            credits = credits,
            instructor = "Prof",
            prerequisite = prerequisite,
            tags = listOf("Tag"),
            description = "",
            schedule = "",
            location = "",
            instructorTitle = "Title",
            instructorEmail = "p@nmsu.edu",
            instructorImageUrl = "",
            isEnrolled = isEnrolled,
            isPrereqSatisfied = isPrereqSatisfied
        )
    }
}
