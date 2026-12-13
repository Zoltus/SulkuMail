import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":app:shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "fi.sulku.sulkumail.MainKt"

        buildTypes.release.proguard {
            configurationFiles.from(project.file("proguard-rules.pro"))
            optimize = false // ProGuard's optimiser breaks Navigation3 bytecode (VerifyError); shrinking stays on.
        }

        jvmArgs += listOf(
            "-Xmx512m",
            "-XX:+UseSerialGC",
            "-XX:TieredStopAtLevel=1",
            "-Xshare:auto",
        )

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "SulkuMail"
            packageVersion = "1.0.0"
            includeAllModules = true // avoid missing-JDK-module crashes (sqlite, TLS, etc.)

            windows {
                menu = true
                shortcut = true
                perUserInstall = true // no admin needed
                upgradeUuid = "6f1c2a7e-3b9d-4e2a-9c51-8d7f0b4a1e23"
            }
        }
    }
}