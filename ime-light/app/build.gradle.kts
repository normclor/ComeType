plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun computeVersionCode(versionName: String): Int {
    val regex = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:[-.]?(alpha|beta|rc)[-.]?(\d+))?(?:[-.]?lts)?$""", RegexOption.IGNORE_CASE)
    val match = regex.matchEntire(versionName.trim()) ?: return 1
    val major = match.groupValues[1].toInt()
    val minor = match.groupValues[2].toInt()
    val patch = match.groupValues[3].toInt()
    val preKind = match.groupValues[4].lowercase()
    val preNum = match.groupValues[5].toIntOrNull() ?: 0
    val offset = when (preKind) {
        "alpha" -> 10 + minOf(preNum, 29)
        "beta" -> 40 + minOf(preNum, 29)
        "rc" -> 70 + minOf(preNum, 28)
        else -> 99
    }
    return major * 1_000_000 + minor * 10_000 + patch * 100 + offset
}

android {
    namespace = "com.antigravity.ime.light"
    compileSdk = 35

    val resolvedVersionName = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.0"
    val resolvedVersionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: computeVersionCode(resolvedVersionName)

    defaultConfig {
        applicationId = "com.antigravity.ime.light"
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
    }

    val envStore = System.getenv("SIGNING_STORE_PATH")
    val releaseStoreFile = if (!envStore.isNullOrBlank()) {
        file(envStore)
    } else {
        file("../../keystore/antigravity-release.jks")
    }
    if (System.getenv("REQUIRE_RELEASE_SIGNING") == "true" && !releaseStoreFile.exists()) {
        throw GradleException("Release signing keystore is required (set RELEASE_KEYSTORE_BASE64 / SIGNING_STORE_PATH).")
    }

    signingConfigs {
        if (releaseStoreFile.exists()) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "antigravity123"
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "antigravity"
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "antigravity123"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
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
