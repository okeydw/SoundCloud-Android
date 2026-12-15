import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val appVersionName = "0.5.0"
val appVersionCode = 17
val coreRequested = providers.gradleProperty("coreAbis").orElse("arm64-v8a,armeabi-v7a,x86_64,x86").get()
    .split(',').map { it.trim() }.distinct().sorted()
val coreJni = layout.buildDirectory.dir("generated/coreJniSets/" + coreRequested.joinToString("+"))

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

    val ciKeystore = System.getenv("KEYSTORE_FILE")

    signingConfigs {
        if (ciKeystore != null) {
            create("release") {
                storeFile = file(ciKeystore)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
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

    sourceSets {
        getByName("main").jniLibs.srcDir(coreJni)
        getByName("lite") {
            java.srcDir("src/shared/java")
            java.srcDir("src/discord/java")
        }
        getByName("full") {
            java.srcDir("src/shared/java")
            java.srcDir("src/discord/java")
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

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.systemProperty("yt.live", (project.findProperty("yt.live") ?: "false").toString())
            it.testLogging {
                showStandardStreams = project.findProperty("yt.live") == "true"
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

val coreRoot = rootProject.layout.projectDirectory.dir("native/core")
val coreSdk = androidComponents.sdkComponents.sdkDirectory.get().asFile
val coreNdk = coreSdk.resolve("ndk/30.0.15729638")
val coreWindows = System.getProperty("os.name").startsWith("Windows")
val coreHost = if (coreWindows) "windows-x86_64" else if (System.getProperty("os.name").startsWith("Mac")) "darwin-x86_64" else "linux-x86_64"
val coreToolchain = coreNdk.resolve("toolchains/llvm/prebuilt/$coreHost")
val coreCmake = coreSdk.resolve("cmake/4.1.2/bin")
val coreTargets = mapOf(
    "arm64-v8a" to Pair("aarch64-linux-android", "aarch64-linux-android"),
    "armeabi-v7a" to Pair("armv7-linux-androideabi", "armv7a-linux-androideabi"),
    "x86_64" to Pair("x86_64-linux-android", "x86_64-linux-android"),
    "x86" to Pair("i686-linux-android", "i686-linux-android"),
)
require(coreRequested.isNotEmpty() && coreRequested.all { it in coreTargets })
val coreCopies = coreRequested.map { abi ->
    val (target, clangTarget) = coreTargets.getValue(abi)
    val suffix = if (coreWindows) ".cmd" else ""
    val targetEnv = target.replace('-', '_')
    val buildCore = tasks.register<Exec>("buildCore${abi.replace('-', '_')}") {
        workingDir(coreRoot)
        commandLine("cargo", "+1.99.1", "build", "--locked", "--release", "--target", target)
        environment("ANDROID_NDK_HOME", coreNdk.absolutePath)
        environment("CMAKE_TOOLCHAIN_FILE", coreRoot.file("cmake/$abi.cmake").asFile.absolutePath)
        environment("CMAKE_GENERATOR", "Ninja")
        environment("LIBCLANG_PATH", coreToolchain.resolve("lib").absolutePath)
        if (coreWindows) environment("LIBCLANG_PATH", coreToolchain.resolve("bin").absolutePath)
        environment("PATH", coreCmake.absolutePath + File.pathSeparator + coreToolchain.resolve("bin").absolutePath + File.pathSeparator + System.getenv("PATH"))
        environment("CC_$targetEnv", coreToolchain.resolve("bin/clang${if (coreWindows) ".exe" else ""}").absolutePath)
        environment("CXX_$targetEnv", coreToolchain.resolve("bin/clang++${if (coreWindows) ".exe" else ""}").absolutePath)
        environment("CFLAGS_$targetEnv", "--target=${clangTarget}26")
        environment("CXXFLAGS_$targetEnv", "--target=${clangTarget}26")
        environment("BINDGEN_EXTRA_CLANG_ARGS", "--target=${clangTarget}26")
        environment("AR_$targetEnv", coreToolchain.resolve("bin/llvm-ar${if (coreWindows) ".exe" else ""}").absolutePath)
        environment("CARGO_TARGET_${targetEnv.uppercase()}_LINKER", coreToolchain.resolve("bin/${clangTarget}26-clang$suffix").absolutePath)
        environment("CARGO_TARGET_${targetEnv.uppercase()}_RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384")
        inputs.dir(coreRoot.dir("src"))
        inputs.dir(coreRoot.dir("vendor"))
        inputs.dir(coreRoot.dir("cmake"))
        inputs.files(coreRoot.file("Cargo.toml"), coreRoot.file("Cargo.lock"), coreRoot.file("rust-toolchain.toml"))
        outputs.file(coreRoot.file("target/$target/release/libscd_mobile_core.so"))
    }
    tasks.register<Sync>("copyCore${abi.replace('-', '_')}") {
        dependsOn(buildCore)
        from(coreRoot.file("target/$target/release/libscd_mobile_core.so"))
        val sysrootTarget = if (abi == "armeabi-v7a") "arm-linux-androideabi" else target
        from(coreToolchain.resolve("sysroot/usr/lib/$sysrootTarget/libc++_shared.so"))
        into(coreJni.map { it.dir(abi) })
    }
}
tasks.matching { it.name.matches(Regex("merge.*JniLibFolders")) }.configureEach { dependsOn(coreCopies) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")

    implementation("androidx.media3:media3-exoplayer:1.9.0")
    implementation("androidx.media3:media3-inspector:1.9.0")
    implementation("androidx.media3:media3-session:1.9.0")
    implementation("androidx.media3:media3-datasource:1.9.0")
    implementation("androidx.media3:media3-database:1.9.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")

    implementation("com.google.guava:guava:33.3.1-android")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("sh.calvin.reorderable:reorderable:3.1.0")

    "fullImplementation"("dev.chrisbanes.haze:haze:1.6.0")
    "fullImplementation"("androidx.camera:camera-camera2:1.5.0")
    "fullImplementation"("androidx.camera:camera-lifecycle:1.5.0")
    "fullImplementation"("androidx.camera:camera-view:1.5.0")
    "fullImplementation"("com.google.mlkit:barcode-scanning:17.3.0")

    testImplementation("junit:junit:4.13.2")
}
