plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.bookreader.app"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.bookreader.app" // temporary until the app is named
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.2"
        // Every phone sold; the others are only for emulators, and each adds the scan reader again.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildTypes {
        // Beside the real app, with its own library, so tests can never harm a reader's books.
        debug { applicationIdSuffix = ".debug" }
        release {
            // shortcut: signed with this computer's debug key so it can be installed for testing; make a real key before publishing
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

// Test names with spaces need Android 11 or later; the app itself still supports Android 8.
androidComponents { beforeVariants(selector().withBuildType("debug")) { it.minSdk = 30 } }

room3 { schemaDirectory("$projectDir/schemas") }

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.appcompat)
    implementation(libs.core)
    implementation(libs.fragment)
    implementation(libs.fragment.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.framework)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.serialization)
    implementation(libs.pdfbox)
    implementation(libs.mlkit.text)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(libs.junit)
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.junit)
}
