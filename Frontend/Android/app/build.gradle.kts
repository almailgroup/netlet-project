plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

/* The words, the departments, the rules, the pictures and the font are the
   iPhone app's own exported files (`pnpm ios:resources` writes them from
   `Shared/`), read here as they are rather than copied, so the two apps can
   never say different things. The recorded demo answers come with debug
   builds and the tests alone. */
val ios = rootProject.file("../iOS/NetLet/Resources")

android {
    namespace = "com.netlet.marketplace"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.netlet.marketplace"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("NETLET_BUILD_NUMBER") ?: "1").toInt()
        versionName = "1.0"
        buildConfigField("String", "API_BASE_URL", "\"https://netlet.net\"")
        // A debug build answers from the recordings when asked (`-PnetletDemo`), as the iPhone's `-NetLetDemo` does.
        buildConfigField("boolean", "DEMO", (project.findProperty("netletDemo") == "true").toString())
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs("$ios/Generated", "$ios/Web", "$ios/Fonts")
        }
        getByName("debug") {
            assets.srcDirs("$ios/Demo")
        }
        getByName("test") {
            assets.srcDirs("$ios/Demo")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                // A sandbox that cannot reach Maven Central names a mirror for
                // Robolectric's own download of Android's classes.
                System.getenv("ROBOLECTRIC_REPO")?.let { test.systemProperty("robolectric.dependency.repo.url", it) }
            }
        }
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.test.manifest)
}
