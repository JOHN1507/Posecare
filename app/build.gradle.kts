import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.posecare.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.posecare.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.1-prototipe"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "task" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    val camerax = "1.3.4"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // MediaPipe Pose Landmarker (deteksi 33 titik tubuh, berjalan di HP)
    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// Unduh model pose sekali saat build pertama (butuh internet), disimpan di assets
val modelUrl = "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task"
val downloadPoseModel by tasks.registering {
    val dest = file("src/main/assets/pose_landmarker_lite.task")
    outputs.file(dest)
    doLast {
        if (!dest.exists() || dest.length() < 1000) {
            dest.parentFile.mkdirs()
            println("Mengunduh model pose ke ${dest.path} ...")
            URI(modelUrl).toURL().openStream().use { input ->
                dest.outputStream().use { input.copyTo(it) }
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(downloadPoseModel) }
