import java.util.Base64

// One version for everything: the VERSION file at the repository root (scripts/version.sh sets it).
val appVersion = rootProject.file("VERSION").readText().trim()
val appVersionCode = appVersion.substringBefore('-').split('.').map { it.toInt() }.let { (a, b, c) -> a * 10_000 + b * 100 + c }

/** Release signing comes from the environment (GitHub secrets in CI). Without it, release builds stay unsigned. */
val keystoreB64: String? = System.getenv("ANDROID_KEYSTORE_B64")

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.lin8x.fluidtv"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.lin8x.fluidtv"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        if (!keystoreB64.isNullOrBlank()) create("release") {
            val f = layout.buildDirectory.file("release.p12").get().asFile
            f.parentFile.mkdirs(); f.writeBytes(Base64.getDecoder().decode(keystoreB64))
            storeFile = f; storeType = "PKCS12"
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: "fluidtv"
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: System.getenv("ANDROID_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        // Compress native libraries (WireGuard, zstd) to keep the APK small.
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES")
    }
    dependenciesInfo {
        // F-Droid: no Google-signed dependency metadata blob in the APK
        includeInApk = false
        includeInBundle = false
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // Installs the baseline profile (src/main/baseline-prof.txt) on first start, also for sideloaded installs.
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.documentfile)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
    implementation(libs.wireguard.tunnel)
    implementation("${libs.zstd.jni.get().module}:${libs.versions.zstd.get()}@aar")
    implementation(libs.jsch)
    implementation(libs.bouncycastle)
    implementation(libs.commons.net)
    testImplementation(libs.junit)
    implementation(libs.smbj)
    debugImplementation(libs.compose.ui.tooling)
}
