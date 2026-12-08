plugins {
    id("com.android.application")
}

val requestedPackage = (findProperty("longboardPackage") as String?)
    ?.trim()
    ?.ifEmpty { null }

fun complicationPackage(buildType: String): String =
    requestedPackage ?: if (buildType == "release") "com.insulinriver.longboard" else "io.insulinriver.cairn.test"

fun registerWatchfaceXml(buildType: String) {
    val pkg = complicationPackage(buildType)
    val taskName = "generateWatchfaceXml${buildType.replaceFirstChar { it.uppercase() }}"
    tasks.register(taskName) {
        val input = layout.projectDirectory.file("src/watchface/watchface.xml")
        val output = layout.buildDirectory.file("generated/watchface/$buildType/res/raw/watchface.xml")
        inputs.file(input)
        inputs.property("longboardPackage", pkg)
        outputs.file(output)
        doLast {
            val text = input.asFile.readText().replace("@LONGBOARD_PACKAGE@", pkg)
            val out = output.get().asFile
            out.parentFile.mkdirs()
            out.writeText(text)
        }
    }
}

registerWatchfaceXml("debug")
registerWatchfaceXml("release")

android {
    namespace = "io.insulinriver.cairn.test.watchface"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.insulinriver.cairn.test.watchface"
        minSdk = 34
        targetSdk = 36
        versionCode = 2_000_072
        versionName = "0.7.0-shadow"
    }
    buildTypes {
        release {
            // Local release builds sign with the debug key, same as the WFF samples.
            // Play re-signs the uploaded bundle.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = false
        }
    }
    sourceSets.named("debug") {
        res.srcDir(layout.buildDirectory.dir("generated/watchface/debug/res"))
    }
    sourceSets.named("release") {
        res.srcDir(layout.buildDirectory.dir("generated/watchface/release/res"))
    }
    buildFeatures {
        buildConfig = false
        resValues = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    }
}

tasks.named("preBuild").configure {
    dependsOn("generateWatchfaceXmlDebug", "generateWatchfaceXmlRelease")
}
