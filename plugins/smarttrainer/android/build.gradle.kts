plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fittrack.smarttrainer.android"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    implementation(project(":ui"))
    api(project(":plugins:smarttrainer:core"))
    implementation(project(":shared:android"))
    implementation(project(":insights"))
}
