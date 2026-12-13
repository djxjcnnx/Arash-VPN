plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "app.arash.vpn"
    compileSdk = 34
    defaultConfig { applicationId = "app.arash.vpn"; minSdk = 26; targetSdk = 28; versionCode = 1; versionName = "0.1"
        ndk { abiFilters += "arm64-v8a" } }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    // targetSdk 28 on purpose: lets the app run the Aether binary from its own storage (sideloaded app).
    kotlinOptions { jvmTarget = "17" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(files("libs/hev-socks5-tunnel.aar"))
}
