import java.io.File

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val coreRequested = providers.gradleProperty("coreAbis").orElse("arm64-v8a,armeabi-v7a,x86_64,x86").get()
    .split(',').map { it.trim() }.distinct().sorted()
val coreJni = layout.buildDirectory.dir("generated/coreJniSets/" + coreRequested.joinToString("+"))

android {
    namespace = "com.scd.android.core"
    compileSdk = 35
    ndkVersion = "30.0.15729638"

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        getByName("main").jniLibs.srcDir(coreJni)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

val coreRoot = rootProject.layout.projectDirectory.dir("native/core")
val coreSdk = androidComponents.sdkComponents.sdkDirectory.get().asFile
val coreNdk = coreSdk.resolve("ndk/30.0.15729638")
val osName = providers.systemProperty("os.name").get()
val coreWindows = osName.startsWith("Windows")
val coreHost = if (coreWindows) "windows-x86_64" else if (osName.startsWith("Mac")) "darwin-x86_64" else "linux-x86_64"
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
        environment("PATH", coreCmake.absolutePath + File.pathSeparator + coreToolchain.resolve("bin").absolutePath + File.pathSeparator + providers.environmentVariable("PATH").orElse("").get())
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
    api(project(":domain"))
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    api(composeBom)
    api("androidx.compose.material3:material3")
    api("androidx.compose.ui:ui-tooling-preview")
    api("androidx.activity:activity-compose:1.10.1")
    api("androidx.core:core-ktx:1.16.0")
    api("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    api("androidx.media3:media3-exoplayer:1.9.5")
    api("androidx.media3:media3-inspector:1.9.5")
    api("androidx.media3:media3-session:1.9.5")
    api("androidx.media3:media3-datasource:1.9.5")
    api("androidx.media3:media3-database:1.9.5")
    api("io.coil-kt:coil-compose:2.7.0")
    api("androidx.palette:palette-ktx:1.0.0")
    api("com.google.guava:guava:33.8.0-android")
    testImplementation("junit:junit:4.13.2")
}
