plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.dowidget"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "app.dowidget"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }
    signingConfigs {
        // Shared non-secret key so every CI build installs over the last one.
        create("shared") {
            storeFile = rootProject.file("keystore/dowidget.jks")
            storePassword = "dowidget"; keyAlias = "dowidget"; keyPassword = "dowidget"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("shared") }
        release {
            // R8 (full mode) + resource shrinking: smaller dex, inlined Compose, faster cold start and scrolling.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
}
dependencies {
    implementation(project(":design"))
    implementation(project(":data"))
    implementation(project(":widgets"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coil.compose)
    implementation(libs.glance.appwidget)
    // Compiles the libraries' baseline profiles (Compose, Glance) at install, also for a sideloaded APK.
    implementation(libs.profileinstaller)
    // Wear Data Layer: phone -> Galaxy Watch sync (app.dowidget.wear.WearSync).
    implementation(libs.play.wearable)
    implementation(libs.coroutines.play.services)
    debugImplementation(libs.compose.ui.tooling)
}
