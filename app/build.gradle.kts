plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "uz.nikohapp"
    compileSdk = 35
    defaultConfig {
        applicationId = "uz.nikohapp"; minSdk = 23; targetSdk = 35
        versionCode = System.getenv("NIKOH_VERSION_CODE")?.toIntOrNull() ?: 2
        versionName = System.getenv("NIKOH_VERSION_NAME") ?: "1.1.0"
    }
    signingConfigs {
        val filePath = System.getenv("NIKOH_KEYSTORE_PATH")
        val password = System.getenv("NIKOH_KEYSTORE_PASSWORD")
        if (!filePath.isNullOrBlank() && !password.isNullOrBlank()) {
            create("nikohRelease") { storeFile = file(filePath); storePassword = password; keyAlias = "nikohapp"; keyPassword = password }
        }
    }
    buildTypes { getByName("release") { signingConfig = signingConfigs.findByName("nikohRelease"); isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.core:core-ktx:1.15.0") }
