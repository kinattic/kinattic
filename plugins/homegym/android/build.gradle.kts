plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.homegym.android"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":insights"))
    api(project(":plugins:homegym:core"))
    implementation(project(":shared:android"))
    implementation(libs.reorderable)
}
