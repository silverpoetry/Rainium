plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "silverpoetry.rainium.feature.downloads"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "silverpoetry.rainium.downloads.DownloadCheck"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { warningsAsErrors = true }
}

dependencies {
    implementation(project(":core:browser"))
    implementation(libs.annotation)
    testImplementation(libs.junit)
}
