plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(project(":shared:core"))
    // Runs the code of device plugins. 1.7 is the last line that keeps to what Android has.
    implementation(libs.rhino)
}

// ./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=plugins/examples/tennis.fittrack
tasks.register<JavaExec>("checkPlugin") {
    group = "verification"
    description = "Runs the conformance checks on a plugin file or a folder of them (-Pplugin=<path>)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("app.fittrack.pluginkit.CheckPluginKt")
    workingDir = rootDir
    args((project.findProperty("plugin") as String?) ?: "plugins/examples")
}
