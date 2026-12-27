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

// Android's classes for the SDK the tests run on, as Robolectric 4.14.1 names
// them. A Robolectric upgrade names another build: its first test run says
// which file it looked for in `robolectric.dependency.dir`.
val robolectricRuntime: Configuration by configurations.creating
val robolectricDir = layout.buildDirectory.dir("robolectric-jars")
val robolectricJars = tasks.register<Sync>("robolectricJars") {
    from(robolectricRuntime)
    into(robolectricDir)
}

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

    // NetLet's own signing key, when the workflow holds it (docs/ANDROID-SIGNING.md):
    // every APK signed by one key installs over the last, and Google's sign-in
    // knows the app by that key's fingerprint. Without it the build machine's
    // own debug key signs, and that is a new key on every GitHub runner.
    val keystore = System.getenv("NETLET_ANDROID_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).exists() }
    signingConfigs {
        if (keystore != null) {
            create("netlet") {
                storeFile = file(keystore)
                storePassword = System.getenv("NETLET_ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NETLET_ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("NETLET_ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            if (keystore != null) signingConfig = signingConfigs.getByName("netlet")
        }
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs("$ios/Generated", "$ios/Web", "$ios/Fonts", "$ios/Sounds", "$ios/Clips")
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
                // Robolectric runs offline, against the copy of Android's
                // classes Gradle fetched above. Left to fetch it itself, it
                // downloaded 191 MB from Maven Central on every CI run,
                // outside Gradle's cache and with no retry, and one network
                // fault failed every screen test at once (run 48286579258).
                test.dependsOn(robolectricJars)
                test.systemProperty("robolectric.offline", "true")
                test.systemProperty("robolectric.dependency.dir", robolectricDir.get().asFile.absolutePath)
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
    // The invoice's check QR, drawn on the phone (the iPhone draws it with Core Image).
    implementation(libs.zxing.core)
    implementation(libs.biometric)
    implementation(libs.fragment)
    implementation(libs.osmdroid)
    implementation(libs.credentials)
    implementation(libs.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.glance.appwidget)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    robolectricRuntime("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7") { isTransitive = false }
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.glance.testing)
    debugImplementation(libs.compose.ui.test.manifest)
}
