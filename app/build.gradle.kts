plugins {
    id("com.android.application")
}

android {
    namespace = "com.etherealnymph.guanlan"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.etherealnymph.guanlan.next"
        minSdk = 29
        targetSdk = 34
        versionCode = 11
        versionName = "1.4.5"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// The app intentionally has no third-party runtime dependencies. Everything is
// built on the Android framework so the WebView shell stays small and predictable.
