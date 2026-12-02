package com.example.coursebadge.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

// HW6 components: the campus check-in badge and the verification photo.
// Stateless like everything else in this file - they take values and emit
// events, so the screen stays free of logic and they render in @Preview.

/**
 * Requirement 1: the CheckedIn badge.
 *
 * The button text changes with state rather than being disabled once checked
 * in, because a student may want to re-verify after walking to a different
 * building.
 */
@Composable
fun CampusCheckInSection(
    isCheckedIn: Boolean,
    isCheckingIn: Boolean,
    onCheckIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CheckedInBadge(isCheckedIn = isCheckedIn)

            if (isCheckingIn) {
                // The GPS fix can take a few seconds, so the wait is visible
                // instead of the button just doing nothing
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    Text(
                        text = "Locating…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Button(
                    onClick = onCheckIn,
                    modifier = Modifier.testTag(TAG_CHECK_IN_BUTTON)
                ) {
                    Text(if (isCheckedIn) "Check in again" else "Check in")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Verifies you're on the NMSU Las Cruces campus using your " +
                    "device location.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun CheckedInBadge(isCheckedIn: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag(TAG_CHECKED_IN_BADGE),
        shape = RoundedCornerShape(50),
        color = if (isCheckedIn) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Text(
            text = if (isCheckedIn) "Checked in on campus" else "Not checked in",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (isCheckedIn) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

/**
 * Requirement 1: the attached verification photo.
 *
 * photoPath is a file inside the app's own storage, not a picker Uri. Coil
 * takes a File directly, and because the app owns the file there is no
 * permission to lose when the process restarts.
 */
@Composable
fun CoursePhotoSection(
    photoPath: String?,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (photoPath == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No photo attached",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            AsyncImage(
                model = File(photoPath),
                contentDescription = "Verification photo for this course",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(12.dp))
                    .testTag(TAG_COURSE_PHOTO)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onPickPhoto,
                modifier = Modifier.testTag(TAG_PICK_PHOTO_BUTTON)
            ) {
                Text(if (photoPath == null) "Attach photo" else "Replace photo")
            }
            if (photoPath != null) {
                TextButton(onClick = onRemovePhoto) {
                    Text("Remove")
                }
            }
        }
    }
}

// Test tags, so the instrumented tests can find these without depending on the
// wording of a label
const val TAG_CHECK_IN_BUTTON = "check_in_button"
const val TAG_CHECKED_IN_BADGE = "checked_in_badge"
const val TAG_COURSE_PHOTO = "course_photo"
const val TAG_PICK_PHOTO_BUTTON = "pick_photo_button"
