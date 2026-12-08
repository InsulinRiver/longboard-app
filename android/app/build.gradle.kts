import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun buildSetting(name: String): String? {
    val localFile = rootProject.file("local.properties")
    val local = Properties()
    if (localFile.isFile) localFile.inputStream().use { local.load(it) }
    return local.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: (findProperty(name) as String?)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }
}


fun mwdatCredential(name: String): String =
    (findProperty(name) as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: "0"

fun gitShortCommit(): String {
    return try {
        val repo = rootProject.projectDir.parentFile
        val proc = ProcessBuilder("git", "-C", repo.absolutePath, "rev-parse", "--short", "HEAD")
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().use { it.readText() }.trim()
        if (proc.waitFor() == 0 && out.matches(Regex("[0-9a-f]{4,40}"))) out else "unknown"
    } catch (_: Exception) {
        "unknown"
    }
}

/** Optional release signing. Unset means release uses the Android debug key. */
data class ExternalSigning(
    val storeFile: String,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

fun externalSigning(): ExternalSigning? {
    val propsPath = buildSetting("LONGBOARD_SIGNING_PROPERTIES")
        ?: rootProject.file("signing.properties").takeIf { it.isFile }?.path
    if (propsPath != null) {
        val propsFile = file(propsPath)
        if (propsFile.isFile) {
            val props = Properties()
            propsFile.inputStream().use { props.load(it) }
            val store = props.getProperty("storeFile")?.trim().orEmpty()
            if (store.isNotEmpty() && file(store).isFile) {
                return ExternalSigning(
                    store,
                    props.getProperty("storePassword").orEmpty(),
                    props.getProperty("keyAlias").orEmpty(),
                    props.getProperty("keyPassword").orEmpty(),
                )
            }
        }
    }
    val store = buildSetting("LONGBOARD_STORE_FILE")
    val storePassword = buildSetting("LONGBOARD_STORE_PASSWORD")
    val alias = buildSetting("LONGBOARD_KEY_ALIAS")
    val keyPassword = buildSetting("LONGBOARD_KEY_PASSWORD")
    if (store != null && storePassword != null && alias != null && keyPassword != null && file(store).isFile) {
        return ExternalSigning(store, storePassword, alias, keyPassword)
    }
    return null
}

val externalReleaseSigning = externalSigning()

android {
    namespace = "io.insulinriver.cairn.test"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.insulinriver.cairn.test"
        minSdk = 29
        targetSdk = 36
        versionCode = 70
        versionName = "0.7.0-shadow"
        buildConfigField("String", "GIT_COMMIT", "\"${gitShortCommit()}\"")
        buildConfigField("long", "BUILD_TIME_UTC_MILLIS", "${System.currentTimeMillis()}L")
        val mwdatApplicationId = mwdatCredential("MWDAT_APPLICATION_ID")
        val mwdatClientToken = mwdatCredential("MWDAT_CLIENT_TOKEN")
        manifestPlaceholders["mwdat_application_id"] = mwdatApplicationId
        manifestPlaceholders["mwdat_client_token"] = mwdatClientToken
        val mwdatFlagFile = layout.buildDirectory.file("mwdat/source.txt")
        val applicationDefault = mwdatApplicationId == "0"
        val tokenDefault = mwdatClientToken == "0"
        tasks.register("mwdatCredentialFlags") {
            outputs.file(mwdatFlagFile)
            doLast {
                val out = mwdatFlagFile.get().asFile
                out.parentFile.mkdirs()
                out.writeText(
                    "application=${if (applicationDefault) "default" else "set"}\n" +
                        "token=${if (tokenDefault) "default" else "set"}\n",
                )
            }
        }
        tasks.matching { it.name == "preDebugUnitTestBuild" }.configureEach {
            dependsOn("mwdatCredentialFlags")
        }
    }
    signingConfigs {
        if (externalReleaseSigning != null) {
            create("externalRelease") {
                storeFile = file(externalReleaseSigning.storeFile)
                storePassword = externalReleaseSigning.storePassword
                keyAlias = externalReleaseSigning.keyAlias
                keyPassword = externalReleaseSigning.keyPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = if (externalReleaseSigning != null) {
                signingConfigs.getByName("externalRelease")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { disable += "NullSafeMutableLiveData" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/LICENSE.md",
                "META-INF/LICENSE-notice.md",
            )
        }
    }
}

tasks.register("assemblePlayRelease") { dependsOn("assembleRelease") }

// navigation-compose aligns lifecycle-viewmodel-compose to 2.9, which pulls Compose UI 1.9.
// Stay on 2.8.7 so the app keeps the Compose 1.7 BOM the screens were built with.
configurations.configureEach {
    resolutionStrategy {
        force("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
        force("androidx.lifecycle:lifecycle-viewmodel-compose-android:2.8.7")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.security:security-crypto:1.0.0")
    implementation("com.meta.wearable:mwdat-core:1.1.0")
    implementation("com.meta.wearable:mwdat-display:1.1.0")
    implementation("androidx.health.connect:connect-client:1.1.0-beta01")
    implementation(project(":watch-core"))
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.14.1")
    implementation("com.google.android.gms:play-services-auth:21.4.0")
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta4")
    implementation("com.google.mlkit:text-recognition:16.0.1") {
        exclude(group = "com.google.android.datatransport", module = "transport-backend-cct")
        exclude(group = "com.google.android.datatransport", module = "transport-runtime")
    }
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.44.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.44.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.android.apps.common.testing.accessibility.framework:accessibility-test-framework:4.1.1")
    testImplementation("org.json:json:20240303")
    testImplementation("org.xerial:sqlite-jdbc:3.47.1.0")
}
