plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Shared look and feel: theme, cards and icons used by the app and every plugin screen.
android {
    namespace = "app.fittrack.ui"
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.material3)
    api(project(":shared:core"))
}
