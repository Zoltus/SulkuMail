rootProject.name = "SulkuMail2026"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        // MSAL's display-mask dependency is only published here.
        maven("https://pkgs.dev.azure.com/MicrosoftDeviceSDK/DuoSDK-Public/_packaging/Duo-SDK-Feed/maven/v1") {
            mavenContent { includeGroup("com.microsoft.device.display") }
        }
        // WebView2's files for C++, used by app/desktopNative.
        ivy("https://api.nuget.org/v3-flatcontainer") {
            patternLayout { artifact("[module]/[revision]/[module].[revision].nupkg") }
            metadataSources { artifact() }
            content { includeGroup("nuget") }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(":app:androidApp")
include(":app:desktopApp")
include(":app:desktopNative")
include(":app:shared")
