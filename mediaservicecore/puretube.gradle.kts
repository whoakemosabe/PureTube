// Puretube's build of its own MediaServiceCore copy (LiTube's common module). The Groovy build.gradle
// is LiTube's, kept unchanged so `git subtree pull` stays clean; settings.gradle.kts points here.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}

// OnlineReadTest needs the published jar and the live network; it is LiTube's release check.
tasks.test { exclude("**/OnlineReadTest.class") }
