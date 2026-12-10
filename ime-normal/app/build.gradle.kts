plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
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
    namespace = "com.antigravity.ime.normal"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    val resolvedVersionName = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.0"
    val resolvedVersionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: computeVersionCode(resolvedVersionName)

    defaultConfig {
        applicationId = "com.antigravity.ime.normal"
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-O3", "-fexceptions")
                val externalMozc = System.getenv("HAVE_EXTERNAL_LIBMOZC") ?: "OFF"
                arguments += listOf("-DHAVE_EXTERNAL_LIBMOZC=$externalMozc")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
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

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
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
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.json:json:20231013")
}
