plugins { alias(libs.plugins.android.library) }

android {
    namespace = "silverpoetry.rainium.chromium"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly(libs.annotation)
    implementation(project(":core:browser"))
    implementation(project(":core:android"))
    testImplementation(libs.junit)
}
