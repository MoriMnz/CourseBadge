package com.example.coursebadge.utils

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Requirement 1: course photo attachment, storage side

/**
 * Copies a picked image into the app's own storage and returns the file path.
 *
 * This exists because of a trap in the photo picker. PickVisualMedia hands back
 * a content:// Uri that the app is granted read access to only until the
 * process dies. Saving that Uri string in Room looks like it works - the image
 * shows up right away - and then comes back as a broken image after the next
 * cold start, or throws SecurityException. The grant is gone, even though the
 * database row is still there.
 *
 * Copying the bytes into filesDir fixes it for good. The file belongs to the
 * app, needs no permission to read, is removed when the app is uninstalled,
 * and Coil loads a File as happily as a Uri.
 */
class PhotoStorage(private val context: Context) {

    private val photoDir: File
        get() = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    /**
     * Returns the absolute path of the saved copy, or null if the image could
     * not be read (the user revoked access, or the file is gone).
     *
     * One file per course, named after the course id, so re-attaching a photo
     * replaces the old one instead of filling up storage with orphans.
     */
    suspend fun savePhotoForCourse(courseId: String, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            val target = File(photoDir, "$courseId.jpg")
            try {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext null
                target.absolutePath
            } catch (e: Exception) {
                // A failed copy can leave a zero-byte file behind, which would
                // render as a broken image later
                target.delete()
                null
            }
        }

    suspend fun deletePhotoForCourse(courseId: String) = withContext(Dispatchers.IO) {
        File(photoDir, "$courseId.jpg").delete()
        Unit
    }

    private companion object {
        const val DIR_NAME = "course_photos"
    }
}
