plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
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
kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
dependencies {
    implementation(project(":core"))
    implementation(project(":stream"))
    // PocketHub starts and dresses com.limelight.Game, whose superclass comes from AppCompat (same version as :stream).
    implementation(libs.androidx.appcompat)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.okhttp.mockwebserver)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
