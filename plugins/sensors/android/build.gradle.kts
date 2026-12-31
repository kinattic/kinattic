plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.sensors.android"
}

dependencies {
    implementation(project(":ui"))
    api(project(":plugin-api"))
    implementation(project(":shared:android"))
}
