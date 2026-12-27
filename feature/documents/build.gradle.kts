plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "silverpoetry.rainium.documents"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 26 }
    buildFeatures { aidl = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { warningsAsErrors = true }
}

dependencies {
    implementation(libs.annotation)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}
