plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// A test-only library: a product depends on it from testImplementation / androidTestImplementation, never from its
// app's own code.
android {
    namespace = "com.turystack.nativetesting"
    compileSdk = libs.versions.compileSdk.get().toInt()
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // As native-ui's: the JVM tests touch no Android class that must answer.
        unitTests.isReturnDefaultValues = true
        // As native-ui's: a test APK on minSdk opens Android's "built for an older version" dialog over the activity.
        targetSdk = libs.versions.targetSdk.get().toInt()
    }
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // TuryProvider, TuryThemeValues, TuryFormatDefaults, TuryPermissions; native-i18n's words come through it.
    api(project(":nativeui"))
    // HttpTransport, HttpResponse, ErrorBody, ApiException, MoldaException: what a generated client runs on.
    api("com.turystack.molda:molda-runtime:0.1.0")
    // setContentWithProviders extends the Compose test rule; the version is native-ui's BOM.
    api(platform(libs.compose.bom))
    api(libs.compose.ui.test.junit4)
    // native-ui's AndroidX Test versions, which replace the older ones the Compose test rule asks for, on the device and
    // on the JVM alike.
    api(libs.androidx.test.junit)
    api(libs.androidx.test.runner)

    testImplementation(libs.junit)

    // The mount is proved on a device: the provider reads Android resources, which a JVM test does not have.
    debugImplementation(libs.compose.ui.test.manifest)
}
