plugins { alias(libs.plugins.android.library) }

android {
    namespace = "silverpoetry.rainium.platform"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { warningsAsErrors = true }
}

dependencies {
    api(project(":core:browser"))
    implementation(libs.annotation)
    implementation(libs.exif)
}
