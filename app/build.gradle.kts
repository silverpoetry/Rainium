plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
}

android {
    namespace = "silverpoetry.rainium"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "silverpoetry.rainium"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        applicationIdSuffix = ".foundation"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { warningsAsErrors = true }
}

dependencies {
    implementation(project(":shell"))
    implementation(project(":core:design"))
    implementation(project(":core:search"))
    implementation(project(":feature:search"))
    implementation(project(":data:local"))
    implementation(project(":core:browser"))
    implementation(project(":core:android"))
    implementation(project(":engine:chromium"))
    implementation(project(":feature:documents"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.fragment)
    implementation(libs.compose.ui)
    implementation(libs.compose.material)
    testImplementation(libs.junit)
}
