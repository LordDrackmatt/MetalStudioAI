plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.metalstudio.score"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.metalstudio.score"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "0.14.1"
    }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("net.alphatab:alphaTab:1.9.0")
}
