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

        // The stream client reads these; a library module doesn't generate them.
        buildConfigField("boolean", "ROOT_BUILD", "false")
        buildConfigField("String", "VERSION_NAME", "\"PocketHub Stream\"")

        externalNativeBuild {
            ndkBuild {
                arguments += "PRODUCT_FLAVOR=nonRoot"
            }
        }
        ndk {
            // The Mangmi Pocket Max is arm64. CI's x86_64 emulator builds pass -PpocketAbis=x86_64.
            abiFilters += providers.gradleProperty("pocketAbis").orElse("arm64-v8a").get().split(',')
        }
    }

    buildFeatures {
        buildConfig = true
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
    implementation("com.google.code.gson:gson:2.13.1")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.preference:preference:1.2.1")
    implementation("com.google.android.material:material:1.13.0")
}
