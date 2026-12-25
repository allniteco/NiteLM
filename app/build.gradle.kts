import java.net.URI
import java.security.MessageDigest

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
// NiteLM Live's speech runtime (Apache-2.0, bundles ONNX Runtime, MIT): the official sherpa-onnx Android release, pinned by
// SHA-256 and cached outside the build directory. Pass -PnitelmSherpaAar=<path> to use a verified local copy instead;
// a locally rebuilt AAR (e.g. the patched Pocket TTS in docs/LIVE_LEDGER.md) also needs its own -PnitelmSherpaSha256.
val sherpaVersion = "2.0.3"
val sherpaSha256 = providers.gradleProperty("nitelmSherpaSha256").orNull?.lowercase()
    ?: "4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50"
val sherpaAar: File = providers.gradleProperty("nitelmSherpaAar").map { file(it) }.orNull
    ?: gradle.gradleUserHomeDir.resolve("caches/nitelm/sherpa-onnx-$sherpaVersion.aar")
fun sha256(file: File): String = file.inputStream().use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1 shl 16)
    while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
    digest.digest().joinToString("") { "%02x".format(it) }
}
if (!sherpaAar.isFile || sha256(sherpaAar) != sherpaSha256) {
    require(providers.gradleProperty("nitelmSherpaAar").orNull == null) { "nitelmSherpaAar does not match the pinned SHA-256" }
    sherpaAar.parentFile.mkdirs()
    val partial = File(sherpaAar.path + ".part")
    URI("https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/sherpa-onnx-$sherpaVersion.aar").toURL()
        .openStream().use { input -> partial.outputStream().use { input.copyTo(it) } }
    require(sha256(partial) == sherpaSha256) { partial.delete(); "Downloaded sherpa-onnx does not match the pinned SHA-256" }
    partial.renameTo(sherpaAar)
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
    // Host tests run LiveVoice, whose only Android calls are Log and SystemClock.
    testOptions { unitTests.isReturnDefaultValues = true }
    lint { abortOnError = true }
}
androidComponents {
    // NiteLM Live is debug-only for now (see NiteApp): release builds leave its native runtime out.
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.addAll(listOf("**/libonnxruntime.so", "**/libsherpa-onnx-*.so"))
    }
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
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation(files(sherpaAar))
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
