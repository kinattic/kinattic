plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(project(":plugin-api"))
    api(project(":content"))
    api(project(":shared:core"))
    // The figures know installed plugins only through InstalledPluginList; the test installs real plugin files.
    testImplementation(project(":plugin-kit"))
}
