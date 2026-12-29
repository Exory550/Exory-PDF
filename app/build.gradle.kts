plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.exory.pdf"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.exory.pdf"
        minSdk = 26
        targetSdk = 34
        versionCode = 14
        versionName = "0.11.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")
}
