pluginManagement {
    val fixthisRepo =
        providers.gradleProperty("fixthisRepo").orNull
            ?: error("Missing required Gradle property: fixthisRepo")
    val agpVersion = providers.gradleProperty("agpVersion").getOrElse("9.0.0")
    val kotlinVersion =
        providers.gradleProperty("kotlinVersion").orNull
            ?: error("Missing required Gradle property: kotlinVersion")
    val fixthisVersion =
        providers.gradleProperty("fixthisVersion").orNull
            ?: error("Missing required Gradle property: fixthisVersion")

    repositories {
        maven { url = uri(fixthisRepo) }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version agpVersion
        id("org.jetbrains.kotlin.plugin.compose") version kotlinVersion
        id("io.github.beyondwin.fixthis.compose") version fixthisVersion
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri(providers.gradleProperty("fixthisRepo").get()) }
        google()
        mavenCentral()
    }
}

rootProject.name = "fixthis-kotlin-consumer-fixture"
include(":app")
