package com.example.coursebadge

import android.app.Application
import android.content.Context
import com.example.coursebadge.data.CourseRepository
import com.example.coursebadge.data.local.AppDatabase
import com.example.coursebadge.data.preferences.DataStoreUserPreferencesRepository
import com.example.coursebadge.data.preferences.UserPreferencesRepository
import com.example.coursebadge.utils.LocationHelper
import com.example.coursebadge.utils.PhotoStorage

// Manual dependency injection container.
//
// Up to HW4 the repository had a default constructor argument and the ViewModel
// could build itself. That stops working in HW5: opening a Room database and a
// DataStore both need a Context, and a ViewModel must never hold one. So the
// objects that need a Context are built once here, at the Application level,
// and the ViewModel factory reads them from here.
//
// An interface rather than a concrete class so a test or a debug build can
// swap in a different container without touching the ViewModel.
interface AppContainer {
    val courseRepository: CourseRepository
    val userPreferencesRepository: UserPreferencesRepository
    // HW6: both need a Context, so they are built here for the same reason the
    // repositories are
    val locationHelper: LocationHelper
    val photoStorage: PhotoStorage
}

class DefaultAppContainer(private val context: Context) : AppContainer {

    // by lazy on both: nothing is opened at app start, only the first time a
    // screen actually asks for data. It is also thread safe, so two coroutines
    // starting at once can't end up with two databases.
    override val courseRepository: CourseRepository by lazy {
        CourseRepository(dao = AppDatabase.getDatabase(context).courseDao())
    }

    override val userPreferencesRepository: UserPreferencesRepository by lazy {
        DataStoreUserPreferencesRepository(context)
    }

    override val locationHelper: LocationHelper by lazy { LocationHelper(context) }

    override val photoStorage: PhotoStorage by lazy { PhotoStorage(context) }
}

// Registered in AndroidManifest.xml with android:name=".CourseBadgeApplication".
// There is one instance for the whole process, so the container (and with it
// the database and the DataStore) is shared by every screen and survives
// rotation, back navigation and the Activity being recreated.
class CourseBadgeApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}
