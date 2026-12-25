plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.camara2004"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.camara2004"
        minSdk = 28
        targetSdk = 34
        versionCode = 3
        versionName = "0.3"
        testInstrumentationRunner = "app.camara2004.FilmTest"
    }
    signingConfigs {
        // The key lives outside the source tree: updates only install when signed with the same one.
        System.getenv("CAMARA_KEYSTORE")?.let { path ->
            create("propia") {
                storeFile = file(path)
                storePassword = "android"
                keyAlias = "camara"
                keyPassword = "android"
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("propia")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
