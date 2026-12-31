plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(project(":plugin-api"))
    api(project(":content"))
    api(project(":insights"))
    implementation(libs.kotlinx.serialization.json)
}
