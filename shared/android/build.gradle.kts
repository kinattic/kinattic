plugins { id("com.android.library") }

// The phone side of :shared:core: GPS, Bluetooth links, the workout notification, the voice coach.
android { namespace = "app.fittrack.shared.android" }

dependencies {
    api(project(":shared:core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
}
