plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.tranchihieu.offlinesing.separation"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones only. 32-bit ARM stays for older ones.
        ndk.abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        // Filled by scripts/fetch_separation_models.sh and ignored by git.
        getByName("androidTest").assets.directories.add("models")
    }
}

// Unit tests run on the computer, so they need the desktop build of the same runtime.
configurations.matching { it.name.contains("UnitTest") }.configureEach {
    exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime-android")
}

dependencies {
    implementation(libs.onnxruntime.android)

    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime.desktop)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
