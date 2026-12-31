plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// The bands and watches KinAttic can be extended with. Nothing in here is part of the app: tools/build_watch_plugins.py
// makes one .fittrack file of each folder, and the tests try those files out on pretend watches.
dependencies {
    testImplementation(project(":plugin-kit"))
    testImplementation(project(":shared:fit"))
    testImplementation(libs.kotlinx.coroutines.test)
}

kotlin.sourceSets.named("test") { kotlin.srcDir(rootProject.file("shared/fit/src/samples/kotlin")) }

// ./gradlew -PjvmOnly=true :plugins:watches:test -PrecordWatchTests=true writes the conversations that go into the files.
tasks.withType<Test>().configureEach {
    systemProperty("recordWatchTests", (project.findProperty("recordWatchTests") as String?) ?: "false")
    systemProperty("rootDir", rootDir.path)
}
