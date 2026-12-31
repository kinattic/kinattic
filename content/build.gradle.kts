plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// The packs next to this file travel inside the app, so everything is there on first start.
tasks.processResources {
    from("catalog.json") { into("app/fittrack/content") }
    from("packs") { into("app/fittrack/content/packs") }
    // Default content: copied to the phone on first start, then the user's to change.
    from("../external-packs") { into("app/fittrack/content/external") }
}

dependencies {
    api(project(":plugin-api"))
}
