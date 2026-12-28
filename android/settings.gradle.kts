// The native test harness of @turystack/native-testing on Android: the :nativetesting library. Its three sources
// are read, never copied:
// - native-ui's library (:nativeui) and native-i18n's module (:nativei18n), compiled as projects of this build from
//   their own folders (read-only: their build output goes under this folder's build/, see build.gradle.kts);
// - molda-runtime, built from molda/runtime/kotlin as an included build, as molda/examples/customer does.
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    // native-ui's own versions (AGP, Kotlin, Compose BOM, JUnit), so nothing here resolves a version of its own.
    versionCatalogs {
        create("libs") {
            from(files("../../native-ui/android/gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "native-testing-android"

include(":nativetesting")

include(":nativeui")
project(":nativeui").projectDir = file("../../native-ui/android/nativeui")
include(":nativei18n")
project(":nativei18n").projectDir = file("../../native-i18n/android/nativei18n")

// com.turystack.molda:molda-runtime.
includeBuild("../../native-molda/runtime/kotlin")
