plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "lk.lifetrack.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "lk.lifetrack.app"
        minSdk = 26
        targetSdk = 34
        // Every GitHub build gets a higher number, so new APKs install over the old one
        val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = run
        versionName = "1.0.$run"
    }

    signingConfigs {
        create("release") {
            storeFile = file("lifetrack.jks")
            storePassword = "lifetrack123"
            keyAlias = "lifetrack"
            keyPassword = "lifetrack123"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    // Text reading from photos (nutrition labels), on the phone, no internet
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // FileProvider for the camera photo
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
    // Sleep API (guesses sleep from phone sensors)
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
