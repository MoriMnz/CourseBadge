package com.example.coursebadge.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.coursebadge.CourseBadgeApplication
import com.example.coursebadge.data.CourseRepository
import com.example.coursebadge.data.preferences.UserPreferencesRepository
import com.example.coursebadge.model.Course
import com.example.coursebadge.model.matchesQuery
import com.example.coursebadge.utils.CheckInResult
import com.example.coursebadge.utils.LocationHelper
import com.example.coursebadge.utils.PhotoStorage
import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import kotlin.math.roundToInt

// UI state

// Unchanged in shape from HW4, so every screen, component and preview written
// for HW3/HW4 still works. What changed is where the values come from: courses,
// enrolledCourseIds and satisfiedPrereqIds are now read out of Room, and
// overridePrereqs and searchQuery out of DataStore. isLoading and errorMessage
// are the only ones that are still purely in memory, which is correct - a
// spinner is about the request happening right now, there is nothing to persist.
data class CourseUiState(
    val courses: List<Course> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val enrolledCourseIds: Set<String> = emptySet(),
    val overridePrereqs: Boolean = false,
    val satisfiedPrereqIds: Set<String> = emptySet(),
    // HW6: device features. photoPaths and checkedInCourseIds come out of Room
    // like the sets above; the two below are transient UI feedback for the
    // check-in that is happening right now, so they stay in memory.
    val photoPaths: Map<String, String> = emptyMap(),
    val checkedInCourseIds: Set<String> = emptySet(),
    val checkingInCourseId: String? = null,
    val checkInMessage: String? = null
) {
    // Derived values, recalculated every time a new copy is made, so they can't
    // get out of sync with the fields above

    val visibleCourses: List<Course> = courses.filter { it.matchesQuery(searchQuery) }

    val enrolledCourses: List<Course> = courses.filter { it.id in enrolledCourseIds }

    val totalCredits: Int = enrolledCourses.sumOf { it.credits }

    // Which loading/error UI to show. Decided here and not in the composables,
    // so the screen only has to read a Boolean. With the Room cache in place
    // the full screen spinner and the full screen error are now only reachable
    // on a genuinely first run (nothing downloaded yet, on this install);
    // after that there are always courses, so a failed refresh falls through
    // to the Snackbar and the cached list stays readable underneath.
    val hasCourses: Boolean get() = courses.isNotEmpty()
    val showFullScreenLoading: Boolean get() = isLoading && !hasCourses
    val showLoadingOverlay: Boolean get() = isLoading && hasCourses
    val showFullScreenError: Boolean get() = !isLoading && errorMessage != null && !hasCourses
    val showErrorSnackbar: Boolean get() = errorMessage != null && hasCourses

    fun findCourse(courseId: String): Course? = courses.find { it.id == courseId }

    fun isEnrolled(course: Course): Boolean = course.id in enrolledCourseIds

    // HW6
    fun photoPathFor(courseId: String): String? = photoPaths[courseId]

    fun isCheckedIn(courseId: String): Boolean = courseId in checkedInCourseIds

    fun isCheckingIn(courseId: String): Boolean = checkingInCourseId == courseId

    // a prerequisite counts as satisfied if the override is on or the student
    // marked it for that course. courses with no prerequisite are always fine
    fun isPrereqSatisfied(course: Course): Boolean =
        course.prerequisite == null || overridePrereqs || course.id in satisfiedPrereqIds

    fun canEnroll(course: Course): Boolean = isPrereqSatisfied(course)
}

// Just the part of the state that is about the request in flight. Keeping it
// separate from CourseUiState is what lets the rest of the state come straight
// out of Room and DataStore instead of being copied into a mutable field.
private data class NetworkState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    // HW6: which course is waiting on a GPS fix, and what the last attempt said
    val checkingInCourseId: String? = null,
    val checkInMessage: String? = null
)

// Requirement 3: the ViewModel combines the local database, the stored
// preferences and the in-memory network state into one CourseUiState.
//
// The important change from HW4 is the direction of the data. Before, the
// ViewModel downloaded a list and held it. Now it never holds the catalog at
// all: it tells the repository to refresh, the repository writes to Room, and
// Room pushes the new rows back up through observeCourses(). The same is true
// for a toggle, the ViewModel writes to the database and waits for the Flow,
// it does not update any local copy. One source of truth, so the screen and
// the stored data can never disagree.
class CourseViewModel(
    private val repository: CourseRepository,
    private val userPreferences: UserPreferencesRepository,
    // HW6. Both are nullable so the existing unit tests can build a ViewModel
    // without them: a JVM test has no Play Services and no filesystem context,
    // and the enrollment and search tests do not touch either feature.
    private val locationHelper: LocationHelper? = null,
    private val photoStorage: PhotoStorage? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _networkState = MutableStateFlow(NetworkState())

    // The search box is kept here rather than read back out of DataStore on
    // every keystroke. A DataStore write is a file write: routing each
    // character through disk and back makes the field lag behind the keyboard.
    // So this holds the live value, it is seeded from DataStore once at
    // startup (below), and every change is also written to DataStore so it is
    // still there on the next launch.
    private val _searchQuery = MutableStateFlow("")

    val uiState: StateFlow<CourseUiState> = combine(
        repository.observeCourses(),
        userPreferences.preferences,
        _networkState,
        _searchQuery
    ) { cached, prefs, network, query ->
        CourseUiState(
            courses = cached.courses,
            isLoading = network.isLoading,
            errorMessage = network.errorMessage,
            searchQuery = query,
            enrolledCourseIds = cached.enrolledCourseIds,
            overridePrereqs = prefs.overridePrereqs,
            satisfiedPrereqIds = cached.satisfiedPrereqIds,
            photoPaths = cached.photoPaths,
            checkedInCourseIds = cached.checkedInCourseIds,
            checkingInCourseId = network.checkingInCourseId,
            checkInMessage = network.checkInMessage
        )
    }.stateIn(
        scope = viewModelScope,
        // Eagerly, so uiState.value is correct from the moment the ViewModel
        // exists. WhileSubscribed would stop combining whenever no screen is
        // collecting, which during a rotation means the first frame after the
        // new Activity attaches would show the initial empty state for an
        // instant before Room re-emits.
        started = SharingStarted.Eagerly,
        initialValue = CourseUiState()
    )

    private var loadJob: Job? = null

    init {
        // Restore the saved search text once. first() takes the current value
        // from DataStore and stops collecting, which is what we want here -
        // after this the local flow is in charge.
        viewModelScope.launch {
            _searchQuery.value = userPreferences.preferences.first().searchQuery
        }
        // Then go and get a fresh catalog. If this fails the screen is not
        // empty: whatever Room cached on a previous run is already showing.
        loadCourses()
    }

    // Coroutine + Dispatchers.IO + try/catch/finally, same as HW4. Used for the
    // first load, the Retry button, the Snackbar action, the refresh icon and
    // pull to refresh.
    fun loadCourses() {
        // If a request is already running (a double tap on Retry, or a pull to
        // refresh while it's loading) we don't start a second one
        if (loadJob?.isActive == true) return

        loadJob = viewModelScope.launch {
            _networkState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                // The request, the JSON parsing and the database write all run
                // on the IO pool, so the main thread stays free to draw.
                withContext(ioDispatcher) {
                    repository.refreshCourses()
                }
                // Nothing to assign here. The new rows are in Room, and the
                // Flow above has already pushed them into uiState.
            } catch (e: CancellationException) {
                // Cancellation is not an error, it has to be rethrown so the
                // coroutine actually stops.
                throw e
            } catch (e: Exception) {
                // Offline, timeout, HTTP error or bad JSON. The cached catalog
                // stays on screen and only the message is set.
                _networkState.update { it.copy(errorMessage = e.toUserMessage()) }
            } finally {
                // Runs on success and on failure, so the spinner can never get
                // stuck on the screen.
                _networkState.update { it.copy(isLoading = false) }
            }
        }
    }

    // The Snackbar calls this after it is dismissed, so the same message is not
    // shown again on the next recomposition/rotation.
    fun onErrorMessageShown() {
        _networkState.update { it.copy(errorMessage = null) }
    }

    fun onSearchQueryChanged(query: String) {
        // Update the UI immediately, persist in the background
        _searchQuery.value = query
        viewModelScope.launch { userPreferences.setSearchQuery(query) }
    }

    fun togglePrerequisiteBypass(bypass: Boolean) {
        viewModelScope.launch {
            userPreferences.setOverridePrereqs(bypass)
            if (!bypass) {
                // Turning the override off unenrolls the courses that were only
                // allowed because of it. This is one UPDATE in the DAO rather
                // than a filter over the in-memory set, so the rule is applied
                // to the stored data and can't be lost on the next launch.
                withContext(ioDispatcher) {
                    repository.unenrollCoursesMissingPrereqs()
                }
            }
        }
    }

    fun togglePrerequisiteStatus(courseId: String) {
        val state = uiState.value
        val course = state.findCourse(courseId) ?: return
        val wasSatisfied = courseId in state.satisfiedPrereqIds

        viewModelScope.launch {
            withContext(ioDispatcher) {
                repository.setPrereqSatisfied(courseId, !wasSatisfied)
                // The prerequisite is missing again, so the enrollment it
                // allowed goes away too, unless the global override is still
                // covering this course.
                if (wasSatisfied && !state.overridePrereqs && course.prerequisite != null) {
                    repository.setEnrolled(courseId, false)
                }
            }
        }
    }

    fun toggleCourseEnrollment(courseId: String) {
        val state = uiState.value
        val course = state.findCourse(courseId) ?: return

        val newValue = when {
            state.isEnrolled(course) -> false
            // The button is already disabled in the UI, but the rule is checked
            // here too, so the guard doesn't depend on the screen.
            state.canEnroll(course) -> true
            else -> return
        }

        viewModelScope.launch {
            withContext(ioDispatcher) {
                repository.setEnrolled(courseId, newValue)
            }
        }
    }

    // ---- HW6: campus check-in ----

    /**
     * Requirement 1: runs the GPS check and updates the CheckedIn badge.
     *
     * Called only after the permission launcher in the UI reports a grant, but
     * LocationHelper re-checks anyway - the permission can be revoked from
     * Settings between the grant and the call.
     */
    fun checkInToCourse(courseId: String) {
        val helper = locationHelper ?: return
        if (uiState.value.checkingInCourseId != null) return

        viewModelScope.launch {
            _networkState.update {
                it.copy(checkingInCourseId = courseId, checkInMessage = null)
            }
            // getCurrentLocation waits for a fresh fix, which can take several
            // seconds, so it runs off the main thread like every other
            // long-running call in this ViewModel
            val result = withContext(ioDispatcher) { helper.checkIn() }

            val message = when (result) {
                is CheckInResult.OnCampus -> {
                    repository.setCheckedIn(courseId, true)
                    "Checked in: you're ${result.distanceMeters.roundToInt()} m from campus."
                }
                is CheckInResult.OffCampus -> {
                    // An earlier successful check-in is cleared, otherwise the
                    // badge would keep claiming the student is on campus
                    repository.setCheckedIn(courseId, false)
                    "Too far from campus to check in " +
                            "(${(result.distanceMeters / 1000).roundToInt()} km away)."
                }
                CheckInResult.PermissionDenied ->
                    "Location permission is needed to verify you're on campus."
                CheckInResult.LocationUnavailable ->
                    "Couldn't get a location fix. Try again near a window or outdoors."
            }

            _networkState.update {
                it.copy(checkingInCourseId = null, checkInMessage = message)
            }
        }
    }

    // Called when the UI has shown the message, so it isn't repeated after a
    // rotation
    fun onCheckInMessageShown() {
        _networkState.update { it.copy(checkInMessage = null) }
    }

    fun onLocationPermissionDenied() {
        _networkState.update {
            it.copy(
                checkingInCourseId = null,
                checkInMessage = "Location permission denied. " +
                        "You can enable it in Settings to use campus check-in."
            )
        }
    }

    // ---- HW6: verification photo ----

    /**
     * Requirement 1: attaches the image the photo picker returned.
     *
     * The Uri is copied into the app's own storage and the resulting path is
     * what gets saved, not the Uri itself. See PhotoStorage for why - a picker
     * Uri stops working once the process is killed.
     */
    fun attachPhoto(courseId: String, sourceUri: Uri) {
        val storage = photoStorage ?: return
        viewModelScope.launch {
            val savedPath = storage.savePhotoForCourse(courseId, sourceUri)
            if (savedPath != null) {
                repository.setPhotoPath(courseId, savedPath)
            } else {
                _networkState.update {
                    it.copy(checkInMessage = "Couldn't read that image. Try another one.")
                }
            }
        }
    }

    fun removePhoto(courseId: String) {
        val storage = photoStorage ?: return
        viewModelScope.launch {
            repository.setPhotoPath(courseId, null)
            storage.deletePhotoForCourse(courseId)
        }
    }

    companion object {
        // Manual dependency injection. viewModel() can't call the constructor
        // itself anymore, because the repository needs a Context to open the
        // database, so this factory pulls the already-built repositories off
        // the Application and hands them over.
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                        as CourseBadgeApplication
                CourseViewModel(
                    repository = app.container.courseRepository,
                    userPreferences = app.container.userPreferencesRepository,
                    locationHelper = app.container.locationHelper,
                    photoStorage = app.container.photoStorage
                )
            }
        }
    }
}

// Turns the exception into something a student can actually understand. The
// order of the checks matters here, timeouts and "no internet" are both
// IOExceptions, so the specific ones have to be checked before the general one.
internal fun Throwable.toUserMessage(): String = when (this) {
    // SocketTimeoutException and OkHttp's call timeout both extend this one
    is InterruptedIOException ->
        "The course server took too long to respond. Check your connection and try again."
    // This is what you get in airplane mode or with no Wi-Fi, the server name can't be found
    is UnknownHostException ->
        "No internet connection. Turn on Wi-Fi or mobile data and try again."
    is IOException ->
        "Couldn't reach the course server. Check your connection and try again."
    is HttpException ->
        "The course server returned an error (HTTP ${code()}). Please try again later."
    is JsonParseException ->
        "The course catalog came back in an unexpected format."
    else ->
        "Something went wrong while loading courses. Please try again."
}
