plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    `maven-publish`
}

android {
    namespace = "io.github.beyondwin.fixthis.compose.sidekick"
    compileSdk =
        libs.versions.androidCompileSdk
            .get()
            .toInt()

    defaultConfig {
        minSdk =
            libs.versions.androidMinSdk
                .get()
                .toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    publishing {
        singleVariant("debug") {
            withSourcesJar()
        }
    }
}

dependencies {
    implementation(project(":fixthis-compose-core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.startup)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    constraints {
        // Robolectric brings Bouncy Castle and Guava builds with known
        // advisories onto the unit-test classpath only.
        testImplementation(libs.pin.bcprov) { because("patched floor for a vulnerable Robolectric dependency") }
        testImplementation(libs.pin.guava) { because("patched floor for a vulnerable Robolectric dependency") }
    }

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.activity.compose)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.foundation)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.manifest)
}

val emptyJavadocJar =
    tasks.register<Jar>("emptyJavadocJar") {
        archiveClassifier.set("javadoc")
    }

abstract class GenerateSidekickBuildInfoResourcesTask : org.gradle.api.DefaultTask() {
    @get:org.gradle.api.tasks.OutputDirectory
    abstract val outputDir: org.gradle.api.file.DirectoryProperty

    @get:org.gradle.api.tasks.Input
    abstract val gitSha: org.gradle.api.provider.Property<String>

    @get:org.gradle.api.tasks.Input
    abstract val buildEpoch: org.gradle.api.provider.Property<Long>

    @org.gradle.api.tasks.TaskAction
    fun generate() {
        val target = outputDir.get().file("values/fixthis_build_info.xml").asFile
        target.parentFile.mkdirs()
        target.writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="fixthis_sidekick_build_epoch_ms" translatable="false">${buildEpoch.get()}</string>
                <string name="fixthis_sidekick_git_sha" translatable="false">${gitSha.get()}</string>
            </resources>
            """.trimIndent(),
        )
    }
}

val gitStatusProvider =
    providers
        .exec {
            commandLine("git", "status", "--porcelain")
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map { it.trim() }

val gitShortShaProvider =
    providers
        .exec {
            commandLine("git", "rev-parse", "--short", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map { it.trim().ifBlank { "unknown" } }

val gitCommitEpochProvider =
    providers
        .exec {
            commandLine("git", "log", "-1", "--format=%ct")
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map { it.trim() }

val generateBuildInfoResources =
    tasks.register<GenerateSidekickBuildInfoResourcesTask>("generateBuildInfoResources") {
        outputDir.set(layout.buildDirectory.dir("generated/res/buildinfo/main"))
        gitSha.set(
            gitShortShaProvider.zip(gitStatusProvider) { sha, status ->
                if (status.isEmpty()) sha else "$sha-dirty"
            },
        )
        buildEpoch.set(
            gitCommitEpochProvider.zip(gitStatusProvider) { commitEpochSeconds, status ->
                if (status.isEmpty() && commitEpochSeconds.isNotBlank()) {
                    commitEpochSeconds.toLong() * 1000L
                } else {
                    System.currentTimeMillis()
                }
            },
        )
    }

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(
            generateBuildInfoResources,
            GenerateSidekickBuildInfoResourcesTask::outputDir,
        )
    }
}

afterEvaluate {
    publishing {
        publications {
            create<org.gradle.api.publish.maven.MavenPublication>("debug") {
                from(components["debug"])
                artifactId = "fixthis-compose-sidekick"
                artifact(emptyJavadocJar)
            }
        }
    }
}

// Robolectric downloads android-all jars from Maven Central while tests run,
// with no retry, and Maven Central often answers GitHub runners with HTTP 429
// for these large files. Gradle fetches them once into a folder that CI caches
// (see ci.yml), and Robolectric runs offline against it. After a Robolectric
// upgrade or a new @Config(sdk = ...), the offline run names any missing jar;
// add it to this list.
val robolectricAndroidAllVersions =
    listOf(
        "6.0.1_r3-robolectric-r1-i7", // SDK 23
        "7.1.0_r7-robolectric-r1-i7", // SDK 25
        "14-robolectric-10818077-i7", // SDK 34, the default
        "16-robolectric-13921718-i7", // SDK 36
    )

// One configuration per jar: a single configuration would keep only the
// highest android-all-instrumented version.
val robolectricAndroidAll =
    robolectricAndroidAllVersions.map { version ->
        configurations.create("robolectricAndroidAll${version.substringBefore('-').replace(".", "_")}") {
            isCanBeConsumed = false
            isTransitive = false
            dependencies.add(project.dependencies.create("org.robolectric:android-all-instrumented:$version"))
        }
    }

val robolectricDependencyDir = layout.buildDirectory.dir("robolectric-android-all")

val syncRobolectricAndroidAll =
    tasks.register<Sync>("syncRobolectricAndroidAll") {
        val jarFiles = robolectricAndroidAllVersions.map { version -> "android-all-instrumented-$version.jar" }
        val targetDir = robolectricDependencyDir
        // Skip, without resolving anything, when a cache already restored every jar.
        onlyIf("an android-all jar is missing") {
            jarFiles.any { name ->
                !targetDir
                    .get()
                    .file(name)
                    .asFile.isFile
            }
        }
        from(robolectricAndroidAll)
        into(robolectricDependencyDir)
    }

tasks.withType<Test>().configureEach {
    dependsOn(syncRobolectricAndroidAll)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricDependencyDir.get().asFile.absolutePath)
}
