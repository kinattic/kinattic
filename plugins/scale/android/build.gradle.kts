plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.scale.android"
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":insights"))
    api(project(":plugins:scale:core"))
    implementation(project(":shared:android"))
}
