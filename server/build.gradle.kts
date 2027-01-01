plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "wfd.server"
    compileSdk = 34
    defaultConfig { applicationId = "wfd.server"; minSdk = 26; targetSdk = 33; versionCode = 1; versionName = "0.1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
