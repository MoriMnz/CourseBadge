plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // HW5: Room's annotation processor runs through KSP
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.coursebadge"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.coursebadge"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // HW6 Requirement 3: turn R8 on. This shrinks unused code and
            // obfuscates names, which is why proguard-rules.pro has to keep
            // the classes that are only ever looked up by name at runtime
            // (Room entities, Retrofit DTOs) - see that file.
            //
            // AGP 9 replaced isMinifyEnabled with this optimization block.
            optimization {
                enable = true
            }
            proguardFiles(
                // The -optimize variant is the same default ruleset with R8's
                // optimizations left on
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    // HW4: Retrofit + Gson for the remote course catalog, and OkHttp for the timeouts
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    // HW5: Room caches the catalog locally so the app works offline, and
    // DataStore keeps the override switch and the search box across restarts
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    // HW6: FusedLocationProviderClient for the campus check-in
    implementation(libs.play.services.location)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}