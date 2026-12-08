plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val longboardPackage = (findProperty("longboardPackage") as String?)
    ?.trim()
    ?.ifEmpty { null }
    ?: "io.insulinriver.cairn.test"

android {
    namespace = "io.insulinriver.cairn.test.wear"
    compileSdk = 36
    defaultConfig {
        applicationId = longboardPackage
        minSdk = 34
        targetSdk = 36
        versionCode = 1_000_070
        versionName = "0.7.0-shadow"
        manifestPlaceholders["longboardPackage"] = longboardPackage
        manifestPlaceholders["safeWatchFaces"] = "$longboardPackage.watchface"
    }
    buildFeatures { buildConfig = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    }
}

dependencies {
    implementation(project(":watch-core"))
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.wear.watchface:watchface-complications-data:1.3.0")
    implementation("androidx.wear.watchface:watchface-complications-data-source:1.3.0")
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
