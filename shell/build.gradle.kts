plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose)
}

android {
    namespace = "silverpoetry.rainium.window"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint { warningsAsErrors = true }
}

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:browser"))
    implementation(project(":core:android"))
    implementation(project(":core:search"))
    implementation(project(":feature:search"))
    implementation(project(":feature:scanner"))
    implementation(project(":feature:player"))
    implementation(project(":feature:downloads"))
    implementation(project(":feature:documents"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.icons)
    implementation(libs.compose.material)
    implementation(libs.activity.compose)
    implementation(libs.miuix.nav)
    testImplementation(libs.junit)
}
