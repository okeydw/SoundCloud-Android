plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val appVersionName = "0.5.2-beta"
val appVersionCode = 22

android {
    namespace = "com.scd.android"
    compileSdk = 35
    ndkVersion = "30.0.15729638"

    defaultConfig {
        applicationId = "com.scd.android"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    val ciKeystore = providers.environmentVariable("KEYSTORE_FILE").orNull

    signingConfigs {
        if (ciKeystore != null) {
            create("release") {
                storeFile = file(ciKeystore)
                storePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
            }
        }
    }

    flavorDimensions += "ui"
    productFlavors {
        create("lite") {
            dimension = "ui"
            isDefault = true
            manifestPlaceholders["iconViolet"] = "false"
            manifestPlaceholders["iconBlue"] = "true"
            manifestPlaceholders["iconOrange"] = "false"
        }
        create("full") {
            dimension = "ui"
            applicationIdSuffix = ".full"
            manifestPlaceholders["iconViolet"] = "true"
            manifestPlaceholders["iconBlue"] = "false"
            manifestPlaceholders["iconOrange"] = "false"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (ciKeystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    val ytLive = providers.gradleProperty("yt.live").orElse("false")
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.systemProperty("yt.live", ytLive.get())
            it.testLogging {
                showStandardStreams = ytLive.get() == "true"
            }
        }
    }

    buildFeatures {
        compose = true
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        htmlReport = true
        textReport = true
        disable += setOf("LocalContextGetResourceValueCall", "LocalContextConfigurationRead")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

base {
    archivesName = "SoundCloud-Android-$appVersionName"
}

tasks.register("printVersionName") {
    doLast { println(appVersionName) }
}

dependencies {
    implementation(project(":ui-shared"))
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    debugImplementation("androidx.compose.ui:ui-tooling")

    "fullImplementation"("dev.chrisbanes.haze:haze:1.6.10")
    "fullImplementation"("androidx.camera:camera-camera2:1.5.3")
    "fullImplementation"("androidx.camera:camera-lifecycle:1.5.3")
    "fullImplementation"("androidx.camera:camera-view:1.5.3")
    "fullImplementation"("com.google.mlkit:barcode-scanning:17.3.0")

    testImplementation("junit:junit:4.13.2")
}
