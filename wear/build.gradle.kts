plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
// DoWidget for Wear OS (Galaxy Watch 4 and up: Wear OS 3+, API 30).
// Same applicationId and key as the phone app: the Wear Data Layer only pairs apps that match both.
android {
    namespace = "app.dowidget.wear"
    lint { disable += "InvalidFragmentVersionForActivityResult" }
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "app.dowidget"
        minSdk = 30
        targetSdk = 36
        // Wear APKs of the same package need their own versionCode range next to the phone's.
        versionCode = 1_000_000 + (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0") + "-wear"
    }
    signingConfigs {
        create("shared") {
            storeFile = rootProject.file("keystore/dowidget.jks")
            storePassword = "dowidget"; keyAlias = "dowidget"; keyPassword = "dowidget"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("shared") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    implementation(project(":data"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.work.runtime)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.navigation)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.material)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.wear.complications.source)
    implementation(libs.wear.ongoing)
    implementation(libs.play.wearable)
    implementation(libs.concurrent.futures.ktx)
    implementation(libs.coroutines.play.services)
    implementation(libs.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    debugImplementation(libs.wear.tiles.renderer)
}

// Round-screen renders go to wear/build/renders (CI copies them to ci-out/renders-wear).
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    systemProperty("dowidget.renderDir", layout.buildDirectory.dir("renders").get().asFile.absolutePath)
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
