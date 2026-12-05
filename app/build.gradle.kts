import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
val phase02DeviceTest = providers.gradleProperty("nitelmIsolatedDeviceTest").map { it == "true" }.orElse(false)
val deviceTestSuffix = providers.gradleProperty("nitelmDeviceTestSuffix").map { suffix ->
    require(suffix.matches(Regex("[a-z][a-z0-9]*"))) { "Expected a lowercase device-test package suffix" }
    ".$suffix"
}
val devX86 = providers.gradleProperty("nitelmDevX86").map { it == "true" }.orElse(false)
val productionPrivacyUrl = "https://sites.google.com/view/nitelm-privacy-policy/home"
val productionReportUrl = "https://nitelm-reporting.hello-allniteco.workers.dev/report"
fun publicHttpsProperty(name: String, defaultUrl: String? = null): String {
    val value = providers.gradleProperty(name).orNull ?: defaultUrl ?: return ""
    val uri = URI(value)
    require(value.matches(Regex("https://[A-Za-z0-9.-]+(?::[0-9]+)?/[A-Za-z0-9/_~.-]+")) && uri.host != null) {
        "$name must be a public HTTPS URL without credentials, query or fragment"
    }
    return value
}
android {
    namespace = "com.allniteco.nitelm"
    compileSdk = 37
    ndkVersion = "29.0.14206865"
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" }
    }
    defaultConfig {
        applicationId = "com.allniteco.nitescan"
        minSdk = 26
        providers.gradleProperty("nitelmLlamaArchive").orNull?.let { archive ->
            externalNativeBuild.cmake.arguments += "-DNITELM_LLAMA_ARCHIVE=${file(archive).invariantSeparatorsPath}"
        }
        targetSdk = 37
        versionCode = 3
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "REPORT_URL", "\"${publicHttpsProperty("nitelmReportUrl")}\"")
        buildConfigField("String", "PRIVACY_URL", "\"${publicHttpsProperty("nitelmPrivacyUrl")}\"")
        buildConfigField("boolean", "PRODUCTION_MODEL_GATE", "false")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        debug {
            ndk { abiFilters += if (devX86.get()) "x86_64" else "arm64-v8a" }
        }
        release {
            ndk { abiFilters += "arm64-v8a" }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            buildConfigField("String", "REPORT_URL", "\"${publicHttpsProperty("nitelmReportUrl", productionReportUrl)}\"")
            buildConfigField("String", "PRIVACY_URL", "\"${publicHttpsProperty("nitelmPrivacyUrl", productionPrivacyUrl)}\"")
            buildConfigField("boolean", "PRODUCTION_MODEL_GATE", "true")
        }
    }
    lint { abortOnError = true }
}
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        val suffix = deviceTestSuffix.orNull ?: if (phase02DeviceTest.get()) ".phase02" else ".debug"
        variant.applicationId.set("com.allniteco.nitelm$suffix")
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("dev.chrisbanes.haze:haze:1.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.work:work-runtime:2.12.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
