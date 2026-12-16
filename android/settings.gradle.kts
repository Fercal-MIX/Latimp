// Oglinda Google a Maven Central, ca să nu lovim limita 429 a rulărilor GitHub.
pluginManagement {
    repositories { google(); maven(url = "https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); maven(url = "https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral() }
}
rootProject.name = "latimp"
include(":core", ":app")
