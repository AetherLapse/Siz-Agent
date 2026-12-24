plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.seekit.siz"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.seekit.siz"
        minSdk = 26
        targetSdk = 35
        versionCode = 82
        versionName = "0.9.63-beta"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("SIZ_KEYSTORE_PATH") ?: "/root/.android/siz-release.jks"
            val ksPass = System.getenv("SIZ_KEYSTORE_PASSWORD").orEmpty()
            val keyPass = System.getenv("SIZ_KEY_PASSWORD") ?: ksPass
            require(ksPass.isNotEmpty()) { "SIZ_KEYSTORE_PASSWORD is not set" }
            storeFile = file(ksPath)
            storePassword = ksPass
            keyAlias = "siz-release"
            keyPassword = keyPass
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isDebuggable = false
        }
    }

    buildFeatures { viewBinding = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
        jniLibs { useLegacyPackaging = false }
    }
}

dependencies {
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation(files("libs/sherpa-onnx-1.13.8-arm64.aar"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.github.QWEA0:liquidglass:v2.0.11")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
