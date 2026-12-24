plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "family.heartwatch"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "family.heartwatch"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

val samsungSdk = fileTree("libs") { include("samsung-health-sensor-api*.aar") }
dependencies {
    implementation(samsungSdk)
    testImplementation("junit:junit:4.13.2")
}
tasks.named("preBuild") {
    doFirst {
        if (samsungSdk.isEmpty) throw GradleException(
            "Put samsung-health-sensor-api-*.aar (from developer.samsung.com/health/sensor) in app/libs")
    }
}
