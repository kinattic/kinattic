plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Only the contract between the app and its plugins: interfaces, records, the manifest, the measurements. Calculations
// that plugins share (sensor fusion, body composition, web lookups) are in shared/core, in the same packages.
dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
}
