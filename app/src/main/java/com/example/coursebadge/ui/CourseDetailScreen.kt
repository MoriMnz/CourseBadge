package com.example.coursebadge.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.coursebadge.R
import com.example.coursebadge.model.Course
import com.example.coursebadge.ui.components.CampusCheckInSection
import com.example.coursebadge.ui.components.CodeBadge
import com.example.coursebadge.ui.components.CoursePhotoSection
import com.example.coursebadge.ui.theme.CourseBadgeTheme
import com.example.coursebadge.ui.theme.crimsonTopAppBarColors
import com.example.coursebadge.ui.components.EnrollButton
import com.example.coursebadge.ui.components.InstructorAvatar
import com.example.coursebadge.ui.components.PrerequisiteStatus
import com.example.coursebadge.ui.components.TagRow
import com.example.coursebadge.viewmodel.CourseUiState
import com.example.coursebadge.viewmodel.CourseViewModel

// Screen B: course detail

// receives only the courseId from the navigation argument, and then looks up
// the course in the same ViewModel the dashboard uses. because both screens
// read the same state, enrolling from here also updates the credits on the
// dashboard when you go back
@Composable
fun CourseDetailScreen(
    courseId: String,
    viewModel: CourseViewModel,
    onBackClick: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    // HW6 Requirement 1: runtime location permission.
    //
    // The launcher is remembered here rather than in CourseDetailContent, so
    // the content composable stays stateless and previewable. Android calls
    // the lambda with the user's answer; a grant runs the check immediately so
    // the student doesn't have to press the button twice.
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.checkInToCourse(courseId)
        else viewModel.onLocationPermissionDenied()
    }

    val context = LocalContext.current

    // HW6 Requirement 1: photo attachment.
    //
    // PickVisualMedia is the modern photo picker. It needs no storage
    // permission at all, because the user chooses the one image in a system UI
    // the app never sees, which is also why it works the same on every API
    // level from 19 up.
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        // null means the picker was dismissed without choosing
        if (uri != null) viewModel.attachPhoto(courseId, uri)
    }

    CourseDetailContent(
        courseId = courseId,
        state = state,
        onTogglePrereq = { viewModel.togglePrerequisiteStatus(courseId) },
        onToggleEnrollment = { viewModel.toggleCourseEnrollment(courseId) },
        onCheckIn = {
            // Already granted on a previous visit, so go straight to the GPS
            // read. Asking again would show no dialog and waste a round trip.
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                viewModel.checkInToCourse(courseId)
            } else {
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        },
        onPickPhoto = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onRemovePhoto = { viewModel.removePhoto(courseId) },
        onCheckInMessageShown = viewModel::onCheckInMessageShown,
        onBackClick = onBackClick
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailContent(
    courseId: String,
    state: CourseUiState,
    onTogglePrereq: () -> Unit,
    onToggleEnrollment: () -> Unit,
    onCheckIn: () -> Unit = { },
    onPickPhoto: () -> Unit = { },
    onRemovePhoto: () -> Unit = { },
    onCheckInMessageShown: () -> Unit = { },
    onBackClick: () -> Unit
) {
    // can be null if the id in the route doesn't match any course
    val course = state.findCourse(courseId)

    val snackbarHostState = remember { SnackbarHostState() }

    // The check-in result is reported in a Snackbar. LaunchedEffect keyed on
    // the message means it shows once per message and not again on every
    // recomposition; onCheckInMessageShown clears it so a rotation doesn't
    // bring it back.
    LaunchedEffect(state.checkInMessage) {
        val message = state.checkInMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onCheckInMessageShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(course?.courseCode ?: "Course Details") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back"
                        )
                    }
                },
                colors = crimsonTopAppBarColors()
            )
        }
    ) { innerPadding ->
        if (course == null && state.isLoading) {
            // For HW4 the catalog comes from the network, so the course can be
            // missing just because it was not downloaded yet (for example, if
            // Android recreated the app while it was on this screen)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (course == null) {
            Text(
                text = "Course \"$courseId\" was not found.",
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(16.dp)
            )
        } else {
            // a normal scrolling Column is fine here, this screen only has a
            // few fixed sections, LazyColumn is for long lists
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CourseOverviewSection(course = course, isEnrolled = state.isEnrolled(course))
                InstructorSection(course = course)

                DetailSection(title = "Prerequisite & Enrollment") {
                    PrerequisiteStatus(
                        prerequisite = course.prerequisite,
                        isPrereqSatisfied = state.isPrereqSatisfied(course),
                        isOverrideActive = state.overridePrereqs,
                        onTogglePrereq = onTogglePrereq
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    EnrollButton(
                        isEnrolled = state.isEnrolled(course),
                        canEnroll = state.canEnroll(course),
                        onToggleEnrollment = onToggleEnrollment
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Total enrolled: ${state.totalCredits} hrs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // HW6: the two device features
                DetailSection(title = "Campus Check-In") {
                    CampusCheckInSection(
                        isCheckedIn = state.isCheckedIn(courseId),
                        isCheckingIn = state.isCheckingIn(courseId),
                        onCheckIn = onCheckIn
                    )
                }

                DetailSection(title = "Verification Photo") {
                    CoursePhotoSection(
                        photoPath = state.photoPathFor(courseId),
                        onPickPhoto = onPickPhoto,
                        onRemovePhoto = onRemovePhoto
                    )
                }
            }
        }
    }
}

@Composable
private fun CourseOverviewSection(course: Course, isEnrolled: Boolean) {
    DetailSection(title = null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CodeBadge(code = course.courseCode, isEnrolled = isEnrolled)
            Text(
                text = "${course.credits} CREDITS",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = course.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = course.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        DetailRow(label = "Schedule", value = course.schedule)
        DetailRow(label = "Location", value = course.location)

        Spacer(modifier = Modifier.height(12.dp))

        TagRow(tags = course.tags)
    }
}

@Composable
private fun InstructorSection(course: Course) {
    DetailSection(title = "Instructor") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // same composable as the card, just bigger
            InstructorAvatar(
                imageUrl = course.instructorImageUrl,
                name = course.instructor,
                size = 72.dp
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = course.instructor,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = course.instructorEmail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = course.instructorTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// card with an optional title, used for every section so they all look the same
@Composable
private fun DetailSection(
    title: String?,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview(name = "Detail - prerequisite missing", showBackground = true, heightDp = 1000)
@Composable
fun CourseDetailPreview() {
    CourseBadgeTheme {
        CourseDetailContent(
            courseId = "et362",
            state = CourseUiState(courses = previewCourses),
            onTogglePrereq = { },
            onToggleEnrollment = { },
            onBackClick = { }
        )
    }
}
