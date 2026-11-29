import java.util.Properties
plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvmToolchain(21)
}

// Release signing: the keystore and its passwords live OUTSIDE the repo.
// Default location ~/.config/who-writes/keystore/keystore.properties, override with
// WW_KEYSTORE_PROPERTIES. Without it, release builds fall back to the debug key (with a warning).
val releaseKeystoreProps: Properties? = run {
    val path = System.getenv("WW_KEYSTORE_PROPERTIES")
        ?: "${System.getProperty("user.home")}/.config/who-writes/keystore/keystore.properties"
    val f = file(path)
    if (f.isFile) Properties().apply { f.inputStream().use { load(it) } } else null
}

android {
    namespace = "io.whowrites.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.whowrites.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "2.1.0"
    }

    signingConfigs {
        if (releaseKeystoreProps != null) {
            create("release") {
                storeFile = file(releaseKeystoreProps.getProperty("storeFile"))
                storePassword = releaseKeystoreProps.getProperty("storePassword")
                keyAlias = releaseKeystoreProps.getProperty("keyAlias")
                keyPassword = releaseKeystoreProps.getProperty("keyPassword")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Unsigned unless a keystore is configured; debug-signed so it installs for testing.
            signingConfig = if (releaseKeystoreProps != null) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("who-writes: release keystore not found; signing release with the DEBUG key")
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // One APK per ABI keeps the download small (the Go core is ~20 MB per ABI);
    // the universal APK is still produced for sideloading convenience.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(files("libs/wwcore.aar"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
}
