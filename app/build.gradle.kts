plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.sehatapp"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.sehatapp"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // Needed so the TFLite model is packaged uncompressed (required for AssetFileDescriptor/openFd mmap).
    // Also keep litertlm uncompressed for faster access.
    androidResources {
        noCompress += listOf("tflite", "litertlm")
    }

    // LiteRT-LM 0.11.x bundles LiteRT native libs; we also include LiteRT directly for other parts of the app.
    // Resolve duplicate native library collisions during APK packaging.
    packaging {
        jniLibs {
            pickFirsts += listOf(
                "lib/**/libLiteRt.so",
                "lib/**/libLiteRtClGlAccelerator.so"
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.litertlm.android)
    implementation(libs.litert)
    implementation(libs.pdfbox.android)
    implementation(libs.mlkit.text.recognition)
    implementation("com.google.mlkit:image-labeling:17.0.7")
    implementation("com.google.mlkit:object-detection:17.0.1")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
