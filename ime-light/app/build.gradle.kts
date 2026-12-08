plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.antigravity.ime.light"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.antigravity.ime.light"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("VERSION_NAME") ?: "1.0.0"
    }

    signingConfigs {
        create("release") {
            val envStore = System.getenv("SIGNING_STORE_PATH")
            storeFile = if (!envStore.isNullOrBlank()) {
                file(envStore)
            } else {
                file("../../keystore/antigravity-release.jks")
            }
            storePassword = System.getenv("SIGNING_STORE_PASSWORD") ?: "antigravity123"
            keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "antigravity"
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: "antigravity123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val envStore = System.getenv("SIGNING_STORE_PATH")
            val releaseStoreFile = if (!envStore.isNullOrBlank()) file(envStore) else file("../../keystore/antigravity-release.jks")
            signingConfig = if (releaseStoreFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Zero runtime third-party/AndroidX dependencies for ultra-small APK and zero overhead.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
