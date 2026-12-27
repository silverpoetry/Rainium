plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "silverpoetry.rainium.data.local"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { warningsAsErrors = true }
}

dependencies {
    implementation(project(":core:browser"))
    implementation(project(":core:android"))
    implementation(project(":core:search"))
    testImplementation(libs.junit)
}
