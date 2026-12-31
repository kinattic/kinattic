// Plugins go on the root classpath so every module shares one copy.
// Android Gradle Plugin is only added when Android modules are included,
// so the pure Kotlin modules build without Google's Maven (-PjvmOnly=true).
buildscript {
    val jvmOnly = providers.gradleProperty("jvmOnly").orNull == "true"
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
        classpath(libs.kotlin.serialization.plugin)
        if (!jvmOnly) {
            classpath(libs.android.gradle.plugin)
            classpath(libs.kotlin.compose.plugin)
        }
    }
}

// Settings every module shares, so a module's own build file only says what is special about it.
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
    // Tests always run: several read files of the repository that Gradle doesn't know about (docs, plugins, language packs).
    tasks.withType<Test>().configureEach {
        outputs.cacheIf { false }
        outputs.upToDateWhen { false }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        dependencies.add("testImplementation", rootProject.libs.junit)
    }
    listOf("com.android.library", "com.android.application").forEach { id ->
        pluginManager.withPlugin(id) { apply(from = rootProject.file("gradle/android-common.gradle")) }
    }
    // Every module with screens gets Compose and the same AndroidX libraries; its own build file adds the rest.
    pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
        apply(from = rootProject.file("gradle/android-compose.gradle"))
        val libs = rootProject.libs
        dependencies {
            "implementation"(libs.kotlinx.coroutines.android)
            "implementation"(libs.androidx.core.ktx)
            "implementation"(libs.androidx.activity.compose)
            "implementation"(libs.androidx.lifecycle.runtime.compose)
            "implementation"(platform(libs.compose.bom))
            "implementation"(libs.compose.ui)
            "implementation"(libs.compose.material3)
        }
    }
}
