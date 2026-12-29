plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.exory.pdf"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.exory.pdf"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.tom-roush:pdfbox-android:2.0.27.0") }
