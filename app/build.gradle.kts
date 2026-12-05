plugins {
    alias(libs.plugins.android.application)
}

// Accounts and sharing use Firebase. The project's app/google-services.json is private and is NOT in git
// (see docs/FIREBASE_SETUP.md). Without it the app still builds and simply works on this phone only.
val hasFirebaseConfig = file("google-services.json").exists()
if (hasFirebaseConfig) {
    apply(plugin = "com.google.gms.google-services")
} else {
    logger.warn("Nam: app/google-services.json not found, so accounts and sharing are OFF in this build. See docs/FIREBASE_SETUP.md.")
}

android {
    namespace = "com.example.nam"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.nam"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Screens are protected from screenshots (FLAG_SECURE). Only for a one-off build used to take
        // design screenshots: ./gradlew assembleDebug -Pnam.allowScreenshots=true
        val allowShots = (project.findProperty("nam.allowScreenshots") as String?) == "true"
        buildConfigField("boolean", "ALLOW_SCREENSHOTS", allowShots.toString())
        buildConfigField("boolean", "HAS_FIREBASE", hasFirebaseConfig.toString())
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    buildFeatures {
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}