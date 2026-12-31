plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.planner.android"
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":shared:android"))
    api(project(":plugins:planner:core"))
    implementation(libs.kotlinx.serialization.json)
}
