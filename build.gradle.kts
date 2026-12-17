import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask

plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false

    alias(libs.plugins.buildConfig) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlinxSerialization) apply false

    alias(libs.plugins.versions)
}

// `./gradlew dependencyUpdates` lists newer versions. JavaFX stays on its long-term version, so only
// that one's security patches are suggested instead of the next major version.
tasks.withType<DependencyUpdatesTask>().configureEach {
    rejectVersionIf {
        candidate.group == "org.openjfx" && candidate.version.substringBefore('.') != currentVersion.substringBefore('.')
    }
}
