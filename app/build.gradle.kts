plugins {
    id("com.android.application")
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
        }
    }
}
