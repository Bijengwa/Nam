plugins {
    alias(libs.plugins.android.application)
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
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}