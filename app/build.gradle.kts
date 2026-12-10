plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.mnlrc.phoneui"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mnlrc.phoneui"
        minSdk = 26
        targetSdk = 36
        versionCode = 13
        versionName = "13"
    }

    buildTypes {
        release {
            // Optimized build: R8 shrinks and optimizes the code, and the app is not debuggable,
            // so Android can pre-compile Compose's hot paths from the bundled baseline profiles.
            // Debug builds run Compose several times slower. Signed with the same (debug) key as
            // before, so it installs over the existing app and keeps your data.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
}
