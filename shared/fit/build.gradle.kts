plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Reads FIT files, the format sports watches and bike computers save in. What their messages mean follows
// Gadgetbridge (AGPL-3.0-or-later, see NOTICE.md).
dependencies {
    api(project(":shared:core"))
}

// Made-up files of a watch, for the tests here and those of plugins/watches.
kotlin.sourceSets.named("test") { kotlin.srcDir("src/samples/kotlin") }
