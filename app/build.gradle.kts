plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.cockpit.garmin"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cockpit.garmin"
        minSdk = 26
        targetSdk = 35
        // En CI, build.yml fournit VERSION_CODE/VERSION_NAME à partir du
        // numéro de run GitHub : chaque APK est une vraie mise à jour.
        // En local, valeurs de repli inchangées.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 3
        versionName = System.getenv("VERSION_NAME") ?: "1.1"
    }

    signingConfigs {
        create("release") {
            val storeFilePath = System.getenv("KEYSTORE_PATH")
            if (!storeFilePath.isNullOrBlank()) {
                storeFile = rootProject.file(storeFilePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning?.storeFile != null) {
                signingConfig = releaseSigning
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")



    // Tâches périodiques en arrière-plan (WorkManager)
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    // Coil pour afficher le GIF animé et les photos locales
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")

    // Stockage chiffré du PAT GitHub
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Client HTTP pour l'API GitHub
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Chiffrement sealed box (libsodium Android)
    implementation("com.goterl:lazysodium-android:5.1.0@aar")
    implementation("net.java.dev.jna:jna:5.14.0@aar")

    // Health Connect (lecture locale, complément) — 1.1.0-alpha12 :
    // dernière version compatible compileSdk 35 sans relever l'AGP
    // (la stable 1.1.0 exige compileSdk 36). Même choix que le test Muscu.
    implementation("androidx.health.connect:connect-client:1.1.0-alpha12")
}
