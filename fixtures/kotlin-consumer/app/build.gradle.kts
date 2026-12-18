plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.beyondwin.fixthis.compose")
}

val fixthisVersion = providers.gradleProperty("fixthisVersion").get()

android {
    namespace = "com.example.fixthiskotlinconsumer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.fixthiskotlinconsumer"
        minSdk = 23
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.01.01"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.material3:material3")
    // The plugin adds the sidekick to debug builds. Compiling against it as
    // well makes this Kotlin compiler read the sidekick's metadata.
    implementation("io.github.beyondwin:fixthis-compose-sidekick:$fixthisVersion")
}
