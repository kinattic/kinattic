plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.nutrition.android"
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":shared:android"))
    api(project(":plugins:nutrition:core"))
    implementation(project(":insights"))
}
