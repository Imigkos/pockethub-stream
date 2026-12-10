// Streaming code copied from Artemis (ClassicOldSong/moonlight-android, GPLv3) at commit c5cf27f,
// with Moonlight's C core (ClassicOldSong/moonlight-common-c c999436) vendored under src/main/jni.
// See stream/UPSTREAM.md for what was changed from upstream.
plugins {
    id("com.android.library")
}

android {
    // Kept as Artemis's own package so the JNI bindings (com.limelight.nvstream.jni.MoonBridge)
    // and the generated R class match the copied code without edits.
    namespace = "com.limelight"
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        // Artemis's app module defined these; a library module has no application ID or version.
        buildConfigField("boolean", "ROOT_BUILD", "false")
        buildConfigField("String", "APPLICATION_ID", "\"com.pockethub.stream\"")
        buildConfigField("String", "VERSION_NAME", "\"PocketHub Stream (Artemis c5cf27f)\"")
        resValue("string", "app_label", "PocketHub Stream")
        resValue("string", "app_label_root", "PocketHub Stream")
        resValue("string", "app_label_game", "PocketHub Stream")
        resValue("string", "obtainium_app_url", "https://github.com/Imigkos/pockethub-stream")

        externalNativeBuild {
            ndkBuild {
                arguments += "PRODUCT_FLAVOR=nonRoot"
            }
        }
        ndk {
            // The Mangmi Pocket Max is arm64; x86_64 is for the CI emulator.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    compileOptions {
        encoding = "UTF-8"
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    lint {
        disable += "MissingTranslation"
        lintConfig = file("lint.xml")
        // Upstream code: PocketHub's own lint gate applies to :app only.
        abortOnError = false
        checkReleaseBuilds = false
    }

    externalNativeBuild {
        ndkBuild {
            path = file("src/main/jni/Android.mk")
        }
    }

    packaging {
        resources.pickFirsts += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
}

dependencies {
    implementation("org.bouncycastle:bcprov-jdk18on:1.81")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.81")
    implementation("org.jcodec:jcodec:0.2.5")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jmdns:jmdns:3.6.2")
    implementation("com.github.cgutman:ShieldControllerExtensions:1.0.1")
    implementation("com.google.code.gson:gson:2.13.1")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.preference:preference:1.2.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("com.google.android.material:material:1.13.0")
    implementation("com.github.ByteHamster:SearchPreference:v2.5.1")
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
    implementation("com.google.ai.edge.litert:litert:1.4.0")
    implementation("com.google.ai.edge.litert:litert-gpu:1.4.0")
    implementation("org.opencv:opencv:4.12.0")
}
