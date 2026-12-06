plugins { id("com.android.application") }
android {
    namespace = "io.fxfx"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { applicationId = "io.fxfx"; minSdk = 33; targetSdk = 36; versionCode = 13; versionName = "0.13.0-alpha" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
}
dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
}
