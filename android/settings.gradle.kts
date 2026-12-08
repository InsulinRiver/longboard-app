pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "cairn-android"
include(":app")
include(":watch-core")
include(":watchface")
include(":wear")
