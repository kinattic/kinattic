import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.fittrack.app"
    defaultConfig {
        applicationId = "app.fittrack.app"
        targetSdk = 36
        // CI passes -PversionCode=<run number + 100> so each published APK upgrades the last.
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = "0.1." + versionCode
        // The map viewer is native code; phones only need these two of its four builds.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // The key APKs are signed with is not in the repository. -PfittrackSigning=<file> (or the environment variable
    // FITTRACK_SIGNING) names a properties file with storeFile (next to it, or a full path), storePassword, keyAlias and
    // keyPassword. On GitHub the workflow writes that file from the repository's secrets. Every APK that is passed on
    // must be signed with that key, or it won't install over the app people have.
    val signing = ((project.findProperty("fittrackSigning") as String?) ?: System.getenv("FITTRACK_SIGNING"))
        ?.takeIf { it.isNotBlank() }?.let(::File)
    signingConfigs {
        if (signing != null) create("fittrack") {
            val p = Properties().apply { signing.inputStream().use { load(it) } }
            fun need(key: String) = p.getProperty(key)?.takeIf { it.isNotBlank() } ?: error("$signing has no $key")
            storeFile = signing.absoluteFile.parentFile.resolve(need("storeFile"))
            storePassword = need("storePassword")
            keyAlias = need("keyAlias")
            keyPassword = need("keyPassword")
        }
    }

    buildTypes {
        // What is published. Android runs a debug build much slower, too slow for smooth swiping. Debug builds made
        // with the key install over a release too and keep the data; without it they use this machine's own debug key.
        release {
            isMinifyEnabled = false
            if (signing != null) signingConfig = signingConfigs.getByName("fittrack")
        }
        if (signing != null) debug { signingConfig = signingConfigs.getByName("fittrack") }
    }

    // CI passes -PtestBuildType=release: it tests the build it publishes, without compiling a debug one as well.
    testBuildType = (project.findProperty("testBuildType") as String?) ?: "debug"

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // Test classes are shared out over the processor's cores.
            test.maxParallelForks = Runtime.getRuntime().availableProcessors().coerceAtMost(4)
            // The simulated Android needs room: with the default half gigabyte the tests run noticeably slower.
            test.maxHeapSize = "1g"
            test.jvmArgs("-XX:+UseSerialGC")
            // The whole error in the log: on GitHub that is all there is to go by.
            test.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
            // Errors that escape from background work, which the test that fails later doesn't name (UncaughtErrors).
            val uncaught = layout.buildDirectory.file("uncaught-errors.txt").get().asFile
            test.systemProperty("uncaughtErrors", uncaught.path)
            test.doFirst { uncaught.delete() }
            // -PupdateBackupSchemas=true records today's saved formats (BackupFormatsTest);
            // -PwriteBackupSample=<name> writes a sample backup (BackupSamplesTest).
            (project.findProperty("updateBackupSchemas") as String?)?.let { test.systemProperty("fittrack.updateBackupSchemas", it) }
            (project.findProperty("writeBackupSample") as String?)?.let { test.systemProperty("fittrack.writeBackupSample", it) }
            // Robolectric fetches its Android jar itself while the tests run. Maven Central sometimes refuses
            // (HTTP 429), so it asks Google's copy of Maven Central.
            test.systemProperty(
                "robolectric.dependency.repo.url",
                project.findProperty("mavenMirror") ?: "https://maven-central.storage-download.googleapis.com/maven2",
            )
            // -Pscreenshots=<dir> renders the docs screenshots (DocsScreenshots) into that folder.
            (project.findProperty("screenshots") as String?)?.let { test.systemProperty("fittrack.screenshots", it) }
            // -Ptheme=light renders them in the light theme, to look for anything hard to read.
            (project.findProperty("theme") as String?)?.let { test.systemProperty("fittrack.theme", it) }
        }
    }
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":plugin-api"))
    implementation(project(":shared:android"))
    implementation(project(":plugins:smarttrainer:android"))
    implementation(project(":plugins:nutrition:android"))
    implementation(project(":insights"))
    implementation(project(":plugin-kit"))
    implementation(project(":plugins:homegym:android"))
    implementation(project(":plugins:run:android"))
    implementation(project(":plugins:bikeride:android"))
    implementation(project(":plugins:scale:android"))
    implementation(project(":plugins:planner:android"))
    implementation(project(":plugins:healthconnect:android"))
    implementation(project(":plugins:phone:android"))
    implementation(project(":shared:fit"))
    implementation(project(":plugins:sensors:android"))
    implementation(libs.maplibre)
    implementation(libs.compose.ui.tooling.preview)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}

/**
 * The user guide, quick start and their pictures from docs/, plus the example .fittrack files,
 * packed into the app's assets under docs/ so Settings › User guide can show them offline.
 */
abstract class BundleDocs : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val docs: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val images: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val examples: ConfigurableFileCollection
    /** Screenshots of the translated guides, docs/<tag>/images (the text itself travels in the language packs). */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val localImages: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction fun copy() {
        val root = output.get().asFile.resolve("docs")
        root.deleteRecursively()
        root.resolve("images").mkdirs(); root.resolve("files").mkdirs()
        docs.files.forEach { it.copyTo(root.resolve(it.name)) }
        images.files.forEach { it.copyTo(root.resolve("images/" + it.name)) }
        examples.files.forEach { it.copyTo(root.resolve("files/" + it.name)) }
        localImages.files.forEach { it.copyTo(root.resolve(it.parentFile.parentFile.name + "/images/" + it.name)) }
    }
}

val bundleDocs = tasks.register<BundleDocs>("bundleDocs") {
    val docsDir = rootProject.layout.projectDirectory.dir("docs")
    docs.from(listOf("user-guide.md", "quick-start.md", "calories.md", "content-packs.md", "plugin-api.md", "licenses.md", "license-texts.md").map { docsDir.file(it) })
    images.from(docsDir.dir("images").asFileTree.matching { include("*.png") })
    localImages.from(docsDir.asFileTree.matching { include("*/images/*.png"); exclude("images/**") })
    examples.from(
        docsDir.dir("examples").asFileTree.matching { include("*.fittrack") },
        rootProject.layout.projectDirectory.dir("plugins/examples").asFileTree.matching { include("*.fittrack") },
    )
}

/** What changed in the app, one file per change in whats-new/, packed into the assets for the pop-up after an update. */
abstract class BundleWhatsNew : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val notes: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction fun copy() {
        val root = output.get().asFile.resolve("whats-new")
        root.deleteRecursively()
        root.mkdirs()
        notes.files.forEach { it.copyTo(root.resolve(it.name)) }
    }
}

val bundleWhatsNew = tasks.register<BundleWhatsNew>("bundleWhatsNew") {
    notes.from(rootProject.layout.projectDirectory.dir("whats-new").asFileTree.matching { include("*.json") })
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleDocs, BundleDocs::output)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleWhatsNew, BundleWhatsNew::output)
    }
}

// A release without the key could not be installed over the app: better no APK than that one.
tasks.matching { it.name == "packageRelease" }.configureEach {
    doFirst {
        if (android.buildTypes.getByName("release").signingConfig == null)
            throw GradleException("No signing key: pass -PfittrackSigning=<signing.properties> (see app/build.gradle.kts)")
    }
}
