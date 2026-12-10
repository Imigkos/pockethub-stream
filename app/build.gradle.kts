plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.pockethub.launcher"
    compileSdk = 36
    defaultConfig {
        // A separate ID so PocketHub Stream installs next to the regular PocketHub.
        applicationId = "com.pockethub.stream"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("pocketVersionCode").orElse("1").get().toInt()
        versionName = providers.gradleProperty("pocketVersionName").orElse("0.6.0").get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // English only: drops the upstream client's 30-odd translations from the APK.
        resourceConfigurations += "en"
    }
    buildFeatures { compose = true; buildConfig = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testBuildType = "debug"
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        // Local previews remain installable; CI replaces this with the permanent key.
        signingConfig = signingConfigs.getByName("debug")
    }
    val pocketKeystore = providers.environmentVariable("POCKET_KEYSTORE_FILE").orNull
    if (!pocketKeystore.isNullOrBlank()) {
        val password = providers.environmentVariable("POCKET_KEYSTORE_PASSWORD").get()
        signingConfigs {
            create("pocketHub") {
                storeFile = file(pocketKeystore)
                storeType = "PKCS12"
                storePassword = password
                keyAlias = providers.environmentVariable("POCKET_KEY_ALIAS").orElse("pockethub").get()
                keyPassword = password
            }
        }
        buildTypes.getByName("debug").signingConfig = signingConfigs.getByName("pocketHub")
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("pocketHub")
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    // CI invokes full lintRelease explicitly; avoid a second packaging-time pass.
    lint { ignoreTestSources = true; checkReleaseBuilds = false }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    implementation(project(":core"))
    implementation(project(":stream"))
    // PocketHub starts and dresses com.limelight.Game, whose superclass comes from AppCompat (same version as :stream).
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(kotlin("test-junit"))
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
