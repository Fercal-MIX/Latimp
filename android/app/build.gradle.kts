plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services) // app/google-services.json e o legătură spre mobile/google-services.json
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
        // Adresa și cheia publicabilă, ca în src/build_web.sh. -PsbUrl=http://10.0.2.2:… (serverul fals de pe mașina din CI) e singurul caz cu trafic necriptat.
        val sbUrl = findProperty("sbUrl") as String? ?: "https://jzcwmucmxxedvwbtzrvp.supabase.co"
        buildConfigField("String", "SB_URL", "\"$sbUrl\"")
        buildConfigField("String", "SB_KEY", "\"sb_publishable_qZDRrfEWVRhr9xeDBmME9A_y_7wIg5k\"")
        // Cu serverul fals, tokenul de notificări e și el fals: proba nu ajunge la Firebase.
        buildConfigField("boolean", "FIREBASE", "${findProperty("sbUrl") == null}")
        manifestPlaceholders["usesCleartext"] = sbUrl.startsWith("http://10.0.2.2:")
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true // android.util.Log.w en AppState.persist în teste JUnit simple
        // android-all pentru Robolectric, tot din oglinda Google (Maven Central dă 429)
        unitTests.all { it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }; it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/"); it.jvmArgs("--add-opens=java.base/java.net=ALL-UNNAMED") } // SupaTest adaugă PATCH în HttpURLConnection prin reflecție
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
    implementation(libs.firebase.messaging)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
