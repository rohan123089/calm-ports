plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.rohan.calmports"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.rohan.calmports"
        minSdk = 31
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
    }
    // Release signing comes from the environment (GitHub secrets in CI, or exported locally).
    // Nothing secret is in this repo, and without it only the debug build is produced.
    val keystorePath = System.getenv("CALM_KEYSTORE_FILE")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("CALM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CALM_KEY_ALIAS")
                keyPassword = System.getenv("CALM_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        // Installs beside the real app, so a test build never replaces it.
        debug { applicationIdSuffix = ".test" }
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // ScreenshotTest writes a picture of each screen to build/screenshots.
            // Robolectric downloads Android itself at test time; Maven Central refuses some CI runners, so use Google's mirror.
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            }
        }
    }
    // The logic tests also run on a phone, because Android reads some text patterns more strictly than a computer does.
    sourceSets.getByName("androidTest").java.srcDir(layout.buildDirectory.dir("phoneTests"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

val phoneTests by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("phoneTests"))
    from("src/test/java", "../kula/src/test/kotlin") {
        include(Spec<FileTreeElement> { it.isDirectory || !it.file.readText().contains("Robolectric") })
    }
}
tasks.matching { it.name.contains("AndroidTest") }.configureEach { dependsOn(phoneTests) }

dependencies {
    implementation(project(":reader"))
    implementation(project(":kula"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.savedstate.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.auth)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
