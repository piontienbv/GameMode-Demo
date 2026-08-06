import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.gms.google.services)
    alias(libs.plugins.google.firebase.crashlytics)
    alias(libs.plugins.kotzilla)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.google.devtools.ksp)
    id("kotlin-parcelize")
}

val gameVpnLocalProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

fun gameVpnSetting(name: String, default: String): String =
    providers.gradleProperty(name).orNull
        ?: providers.environmentVariable(name).orNull
        ?: gameVpnLocalProperties.getProperty(name)
        ?: default

fun String.asBuildConfigString(): String =
    "\"${replace("\\", "\\\\").replace("\"", "\\\"")}\""

val gameVpnBaseUrl = gameVpnSetting("GAME_VPN_BASE_URL", "https://vpn-api.example.com/")
val gameVpnApiToken = gameVpnSetting("GAME_VPN_API_TOKEN", "")

android {
    namespace = "pion.tech.pionbase"
    compileSdk =
        libs.versions.compileSdkVersion
            .get()
            .toInt()
    defaultConfig {
        applicationId = "co.fingerspinner"
        minSdk =
            libs.versions.minSdkVersion
                .get()
                .toInt()
        targetSdk =
            libs.versions.targetSdkVersion
                .get()
                .toInt()
        versionCode = 1
        versionName = "1.0.0-debug"

        base {
            archivesName.set("AppName_${android.defaultConfig.versionName}_${android.defaultConfig.versionCode}")
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        javaCompileOptions {
            annotationProcessorOptions {
                argument("room.schemaLocation", "$projectDir/schemas")
                argument("room.incremental", "true")
                argument("room.expandProjection", "true")
            }
        }
    }

    flavorDimensions += "backend"
    productFlavors {
        create("mock") {
            dimension = "backend"
            versionNameSuffix = "-mock"
            buildConfigField("boolean", "GAME_VPN_MOCK", "true")
            buildConfigField("String", "GAME_VPN_BASE_URL", "\"https://localhost/\"")
            buildConfigField("String", "GAME_VPN_API_TOKEN", "\"\"")
        }
        create("real") {
            dimension = "backend"
            buildConfigField("boolean", "GAME_VPN_MOCK", "false")
            buildConfigField("String", "GAME_VPN_BASE_URL", gameVpnBaseUrl.asBuildConfigString())
            buildConfigField("String", "GAME_VPN_API_TOKEN", gameVpnApiToken.asBuildConfigString())
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "BASE_URL", "\"https://api.piontech.site/stores/\"")
        }
        release {
            buildConfigField("String", "BASE_URL", "\"https://api.piontech.site/stores/\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk {
                abiFilters += listOf("x86", "x86_64", "armeabi-v7a", "arm64-v8a")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_19
        targetCompatibility = JavaVersion.VERSION_19
    }

    kotlin {
        jvmToolchain(19)
    }


    buildFeatures {
        viewBinding = true
        dataBinding = true
        buildConfig = true
        aidl = true
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    lint {
        // Disable problematic lint detectors that cause crashes
        disable += "NullSafeMutableLiveData"
        // New MVP copy intentionally falls back to the default locale until translations are provided.
        disable += "MissingTranslation"
    }
}
configurations.all {
    resolutionStrategy {
        // Ép buộc loại bỏ module cũ gây xung đột
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-android-extensions-runtime")
    }
}
dependencies {
    implementation(libs.kotzilla.sdk)

    implementation(libs.kotlin.stdlib)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.legacy.support.v4)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)


    // Crash recovery
    implementation(libs.lib.recovery)

    // ViewModel
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.recyclerview)

    // Dependency injection
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Glide
    api(libs.glide)
    ksp(libs.glide.compiler)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics.ktx)
    implementation(libs.firebase.analytics.ktx)
    implementation(libs.firebase.config.ktx)

    // Nav component
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    // Retrofit2
    implementation(libs.retrofit)
    implementation(libs.converter.moshi)
    implementation(libs.moshi.kotlin)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    // Okhttp3
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp3.okhttp)
    implementation(libs.okhttp3.logging.interceptor)

    // Material dialog
    implementation(libs.core)
    implementation(libs.lifecycle)
    implementation(libs.bottomsheets)

    // Auto dimen
    implementation(libs.autodimension)

    // Rounded Image View
    implementation(libs.roundedimageview)

    // Timber
    implementation(libs.timber)

    // Lottie
    implementation(libs.lottie)

    // Chucker
    debugImplementation(libs.chucker.library)
    releaseImplementation(libs.chucker.library.no.op)

    // Room
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Data store
    implementation(libs.androidx.datastore.preferences)

    // Roundable layout
    implementation(libs.roundablelayout)
    implementation(libs.dolphin.ads)

    add("realImplementation", libs.wireguard.tunnel)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp3.mockwebserver)

}
