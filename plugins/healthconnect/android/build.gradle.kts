plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.healthconnect.android"
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":shared:android"))
    implementation(project(":insights"))
    implementation(libs.androidx.health.connect)
}
