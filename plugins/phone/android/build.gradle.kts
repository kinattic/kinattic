plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.phone.android"
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":insights"))
    implementation(project(":shared:android"))
    implementation(libs.androidx.health.connect)
}
