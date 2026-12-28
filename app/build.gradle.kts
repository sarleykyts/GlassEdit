plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.glassedit.app"
    // Satisfies CoGo logsender.aar (requires API 36+) while keeping Backdrop 1.0.6 compatible
    compileSdk = 36

    defaultConfig {
        applicationId = "com.glassedit.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        vectorDrawables {
            useSupportLibrary = true
        }

        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ndk {
                debugSymbolLevel = "NONE"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    androidResources {
        // Required so LiteRT can mmap ormbg.tflite directly from assets/models/
        noCompress += "tflite"
        noCompress += "onnx"
        localeFilters += listOf("en")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // Kyant Backdrop 1.0.6 for glass blur/refraction
    implementation(libs.kyant.backdrop)

    // Bundled ML Kit ONLY (zero play-services-* dependencies)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.segmentation.selfie)

    // LiteRT for on-device ormbg background removal
    implementation(libs.litert)
}

configurations.all {
    resolutionStrategy {
        // Pin transitive AAR versions verified in CoGo's offline localMvnRepository
        force(
            "androidx.drawerlayout:drawerlayout:1.1.1",
            "androidx.customview:customview:1.1.0",
            "com.google.errorprone:error_prone_annotations:2.36.0",
        )
    }
}
