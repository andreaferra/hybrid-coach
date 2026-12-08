plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "it.andreaferra.hybridcoach"
    compileSdk = 36

    defaultConfig {
        applicationId = "it.andreaferra.hybridcoach"
        minSdk = 28
        targetSdk = 35
        // In CI il numero di build diventa versionCode: Android accetta l'aggiornamento solo se cresce
        val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = buildNumber
        versionName = "0.2.$buildNumber"
    }

    // Chiave di firma condivisa (vedi signing/README.md): sempre la stessa, così ogni nuova
    // build si installa sopra la precedente senza perdere i dati. Se in CI ci sono i segreti
    // SIGNING_*, si usano quelli.
    signingConfigs {
        create("shared") {
            val storeFromEnv = System.getenv("SIGNING_KEYSTORE_PATH")
            storeFile = if (storeFromEnv != null) file(storeFromEnv) else rootProject.file("signing/hybridcoach.keystore")
            storePassword = System.getenv("SIGNING_STORE_PASSWORD") ?: "hybridcoach"
            keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "hybridcoach"
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: "hybridcoach"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
            applicationIdSuffix = ".debug" // la debug convive con la release sul telefono
        }
        release {
            // R8: toglie codice e risorse non usati (APK molto più leggero)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    // Health Connect
    implementation("androidx.health.connect:connect-client:1.1.0")

    // Database locale per la palestra
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Impostazioni
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Rete
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Lavori in background (notifica mattutina, aggiornamento widget)
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // Widget nella schermata Home
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")

    testImplementation("junit:junit:4.13.2")
}
