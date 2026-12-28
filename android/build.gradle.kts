// Plugins are declared here once, without applying, so every module resolves native-ui's versions.
plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// native-ui and native-i18n are read-only here: every module builds into this folder's build/, never theirs.
subprojects {
    layout.buildDirectory.set(rootProject.layout.projectDirectory.dir("build/$name"))
}
