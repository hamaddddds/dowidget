plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.dowidget.widgets"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    // Robolectric widget renders (src/test/.../render/WidgetRenderTest.kt) need the merged resources
    // (Glance layouts, :design drawables). Only unit-test tasks use this; assembleRelease is unaffected.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}
dependencies {
    implementation(platform(libs.compose.bom))
    implementation(project(":design"))
    implementation(project(":data"))
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.core.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
}

// Renders go to widgets/build/renders (CI copies them to ci-out/renders). Robolectric SDK 36 needs a Java 21 runtime (CI has it).
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    systemProperty("dowidget.renderDir", layout.buildDirectory.dir("renders").get().asFile.absolutePath)
    // CI runs the plain unit tests in a second invocation with -PskipRenders.
    if (project.hasProperty("skipRenders")) {
        filter { excludeTestsMatching("*WidgetRenderTest*") }
    }
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
