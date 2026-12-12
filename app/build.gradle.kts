plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.flexkey.keyboard"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.flexkey.keyboard"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so `installRelease` installs over `installDebug` builds
            // (same signature, no uninstall). Release is not debuggable, so it is much smoother.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    // Compose is used only for the settings screen; the keyboard itself is a Canvas View.
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
}
