import com.android.build.api.dsl.ManagedVirtualDevice

// Records which of Puretube's classes and methods run at start-up and on Home, so Android can
// compile them ahead of time, and times start-up and scrolling (ScrollBenchmark). Run by hand (see README.md); the result replaces
// app/src/main/baseline-prof.txt.
plugins {
    alias(libs.plugins.android.test)
}

android {
    namespace = "com.whoakemosabe.puretube.baselineprofile"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The timings run on CI's emulator, which the benchmark library refuses by default.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR,DEBUGGABLE"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":app"
    // The benchmark build of the app: release code, not shrunk, debug-signed.
    buildTypes { create("benchmark") { isDebuggable = true; signingConfig = signingConfigs.getByName("debug"); matchingFallbacks += listOf("release") } }
    experimentalProperties["android.experimental.self-instrumenting"] = true

    testOptions.managedDevices.allDevices {
        create<ManagedVirtualDevice>("pixel6Api34") {
            device = "Pixel 6"
            apiLevel = 34
            systemImageSource = "aosp"
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

// Only the benchmark variant makes sense here.
androidComponents { beforeVariants(selector().all()) { it.enable = it.buildType == "benchmark" } }
