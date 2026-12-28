plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.arrgh.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.arrgh.android" // dominio arrgh.app; non cambiare piu dopo la prima pubblicazione su Play
        minSdk = 31
        targetSdk = 36
        versionCode = 7
        versionName = "0.38.2"
    }
    // Firma di rilascio: file e password arrivano dall'ambiente (ARRGH_KEYSTORE, ARRGH_KS_PASS), mai dal repository.
    val ksFile = System.getenv("ARRGH_KEYSTORE")
    signingConfigs {
        if (ksFile != null) create("upload") {
            storeFile = file(ksFile); storePassword = System.getenv("ARRGH_KS_PASS")
            keyAlias = "arrgh-upload"; keyPassword = System.getenv("ARRGH_KS_PASS")
        }
    }
    buildTypes {
        release {
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        // Anteprime di design (Robolectric, grafica nativa): solo con -Ppreviews, cosi' la suite normale resta invariata.
        unitTests.all {
            // prova contro un Deluge vero (container locale): -Pdeluge.url=... -Pdeluge.hash=...
            listOf("deluge.url", "deluge.hash").forEach { k -> project.findProperty(k)?.let { v -> it.systemProperty(k, v.toString()); it.outputs.upToDateWhen { false } } }
            if (project.hasProperty("previews")) {
                it.include("**/previews/**")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("previews.dir", rootProject.file("design-previews").absolutePath)
                it.maxHeapSize = "2g"
                it.outputs.upToDateWhen { false }
            } else it.exclude("**/previews/**")
        }
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")

    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("com.google.zxing:core:3.5.3") // solo per disegnare il QR del backup: nessuna fotocamera
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20251224")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    // solo per le anteprime di design (-Ppreviews): non finisce nell'APK
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
