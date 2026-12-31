plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// What several sports need: GPS maths, units, splits, heart rate zones, GPX, files, Bluetooth packets, sensor fusion,
// body composition and web lookups. Some of it keeps the package app.fittrack.plugin it had in plugin-api.
dependencies {
    api(project(":plugin-api"))
    api(project(":content"))
}
