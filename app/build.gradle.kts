plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.grovestreet.demo"
    compileSdk = 35
    defaultConfig { applicationId = "com.grovestreet.demo"; minSdk = 23; targetSdk = 35; versionCode = 1; versionName = "0.1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") } }
}
dependencies {}