plugins {
    alias(libs.plugins.android.library)
}

android {
    // The NPU dispatch library is loaded from a directory, so native libraries are extracted.
    packaging { jniLibs { useLegacyPackaging = true } }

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

// ONNX Runtime sends usage data to its maker unless told not to, on the computer too.
tasks.withType<Test>().configureEach {
    environment("ORT_DISABLE_TELEMETRY", "1")
}

dependencies {
    implementation(libs.onnxruntime.android)
    implementation(libs.litert)
    implementation(libs.litert.gpu)
    implementation("com.google.ai.edge.litert:litert-npu-runtime-mediatek:2.5.0")

    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime.desktop)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
