import org.jetbrains.compose.desktop.application.dsl.AotMode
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

        // Faster start: packaging runs the app once to save its loaded classes, see AotTraining.kt.
        buildTypes.release.aot { mode = AotMode.AotPrebuild }

        jvmArgs += listOf(
            "-Xms32m", // Java's default is 1/64 of the computer's memory.
            "-Xmx512m",
            // G1 gives memory back while the app is idle; SerialGC only does when the heap fills up.
            "-XX:+UseG1GC",
            "-XX:G1PeriodicGCInterval=30000",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=20",
            "-XX:+UseCompactObjectHeaders", // needs Java 24 or newer
            "-XX:TieredStopAtLevel=1",
            "-Dskiko.renderApi=SOFTWARE", // Draws Compose on the CPU: about 80 MB less memory, and lists scroll as smoothly.
        )

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "SulkuMail"
            packageVersion = providers.gradleProperty("appVersion").get()
            // The parts of Java to include. All of them would add the JetBrains JDK's Chromium browser (jcef).
            // The first line is all of standard Java, the second is what `suggestRuntimeModules` finds on top of it,
            // and the third is what it can't see: old mail encodings, date formats of all languages, screen readers.
            modules(
                "java.se",
                "jdk.httpserver", "jdk.jfr", "jdk.jsobject", "jdk.security.auth", "jdk.unsupported", "jdk.unsupported.desktop", "jdk.xml.dom",
                "jdk.charsets", "jdk.localedata", "jdk.accessibility",
            )

            windows {
                menu = true
                shortcut = true
                perUserInstall = true // no admin needed
                upgradeUuid = "6f1c2a7e-3b9d-4e2a-9c51-8d7f0b4a1e23"
            }
        }
    }
}

// Java ignores the AOT cache if the time of a file has changed, and MSI installers round times to 2 seconds.
// So they're rounded before the cache is made.
tasks.matching { it.name == "createReleaseDistributableImpl" }.configureEach {
    doLast {
        outputs.files.asFileTree.forEach { it.setLastModified(it.lastModified() / 2000 * 2000) }
    }
}
