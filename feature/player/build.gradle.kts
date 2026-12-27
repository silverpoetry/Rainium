plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "silverpoetry.rainium.player"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "silverpoetry.rainium.player.VolumeCheck"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { warningsAsErrors = true }
}

dependencies {
    implementation(libs.media3.hls)
    implementation(project(":core:browser"))
    testImplementation(libs.junit)
}
