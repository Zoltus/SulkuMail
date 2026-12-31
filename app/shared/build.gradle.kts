import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)

    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.ksp) // Used for Room compiler
    alias(libs.plugins.buildConfig)
}

val javafxPlatform: String = run {
    val os = providers.systemProperty("os.name").get().lowercase()
    val arm = providers.systemProperty("os.arch").get() == "aarch64"
    when {
        "win" in os -> "win"
        "mac" in os -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}

kotlin {
    applyDefaultHierarchyTemplate() // keeps iosMain working next to jvmAndAndroidMain below

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
        // The tests aren't built by Xcode, so they have no SQLCipher. They don't open the database either.
        iosTarget.binaries.withType<TestExecutable>().configureEach { linkerOpts("-lsqlite3") }
    }

    jvm()

    android {
        namespace = "fi.sulku.sulkumail.app.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {}
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    sourceSets {
        commonMain.dependencies {
            // From Template
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)

            // Networking
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)

            // Room
            implementation(libs.room.runtime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)

            // Nav
            implementation(libs.navigation3.ui)
            implementation(libs.navigation3.runtime)
            implementation(libs.androidx.lifecycle.viewmodelNavigation3)

            // DI + storage
            implementation(libs.koin.core)
            implementation(libs.koin.annotations)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.ksafe)

            // Icons
            implementation(libs.feather.icons)

            // The system's save dialog, for attachments
            implementation(libs.filekit.dialogs.compose)
        }
        // Code for both Android and desktop, which share the Java libraries.
        val jvmAndAndroidMain = create("jvmAndAndroidMain") { dependsOn(commonMain.get()) }
        androidMain { dependsOn(jvmAndAndroidMain) }
        jvmMain { dependsOn(jvmAndAndroidMain) }

        androidMain.dependencies {
            implementation(libs.sqlcipher.android)
            implementation(libs.ktor.client.android)
            implementation(libs.androidx.webkit) // loads the browser engine that shows HTML mail without freezing the app

            // New mail while the app is closed: background work, notifications and asking to show them
            implementation(libs.androidx.work.runtime)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.compose)

            // Google: Credential Manager account picker + Gmail scope consent
            implementation(libs.android.credentials)
            implementation(libs.androidx.credentials.play.services)
            implementation(libs.android.googleid)
            implementation(libs.android.auth)
            implementation(libs.kotlinx.coroutines.play.services)

            // Microsoft: MSAL (Authenticator broker or in-app WebView)
            implementation(libs.msal)

            // Google "any account": browser sign-in (Custom Tab), the account isn't added to the phone
            implementation(libs.appauth)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.sqlite.framework) // uses the SQLCipher that the Xcode project links into the app
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.java)
            implementation(libs.sqlite.jdbc.crypt)
            implementation(libs.jna.platform) // Windows registry; FileKit and KSafe bring it anyway.

            // JavaFX WebView shows HTML mail on desktop. Its jars hold native code per OS, so the
            // build picks the current one; installers are built on each OS anyway.
            listOf("base", "graphics", "controls", "media", "web", "swing").forEach {
                implementation("org.openjfx:javafx-$it:${libs.versions.javafx.get()}:$javafxPlatform")
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmTest.dependencies {
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

// OAuth client IDs come from local.properties
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
fun localProperty(key: String): String = localProperties.getProperty(key).orEmpty()

buildConfig {
    packageName("fi.sulku.sulkumail")
    buildConfigField("GOOGLE_DESKTOP_CLIENT_ID", localProperty("sulkumail.google.desktopClientId"))
    buildConfigField("GOOGLE_DESKTOP_CLIENT_SECRET", localProperty("sulkumail.google.desktopClientSecret"))
    buildConfigField("MICROSOFT_CLIENT_ID", localProperty("sulkumail.microsoft.clientId"))
    buildConfigField("GOOGLE_WEB_CLIENT_ID", localProperty("sulkumail.google.webClientId"))
    buildConfigField("GOOGLE_ANDROID_CLIENT_ID", localProperty("sulkumail.google.androidClientId"))
    buildConfigField("GOOGLE_IOS_CLIENT_ID", localProperty("sulkumail.google.iosClientId"))
    buildConfigField("MICROSOFT_ANDROID_SIGNATURE_HASH", localProperty("sulkumail.microsoft.androidSignatureHash"))
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)

    add("kspAndroid", libs.room.compiler)
    add("kspJvm", libs.room.compiler)
    add("kspIosArm64", libs.room.compiler)
    add("kspIosSimulatorArm64", libs.room.compiler)
}
