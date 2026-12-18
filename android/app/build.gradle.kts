plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "ro.latimp.app"
    compileSdk = 36
    signingConfigs {
        // Cheia de depanare publică a depozitului: aceeași cu aplicația Capacitor de test, ca actualizarea peste ea să meargă.
        getByName("debug") {
            storeFile = file("../../mobile/debug.keystore"); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    defaultConfig {
        applicationId = "ro.latimp.app"
        minSdk = 24
        targetSdk = 36
        versionCode = (findProperty("vc") as String?)?.toInt() ?: 1
        versionName = "2.0.0-dev"
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true // android.util.Log.w en AppState.persist în teste JUnit simple
        // android-all pentru Robolectric, tot din oglinda Google (Maven Central dă 429)
        unitTests.all { it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }; it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/") }
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.webkit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
