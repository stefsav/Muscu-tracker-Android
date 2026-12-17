plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.stefsav.muscutracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.stefsav.muscutracker"
        minSdk = 26
        targetSdk = 35
        // Surchargés par le CI : ./gradlew assembleRelease -PversionCode=185 -PversionName=1.0.185
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "1.0"
    }

    signingConfigs {
        val keystoreFile = System.getenv("MUSCU_KEYSTORE_PATH")?.let { path ->
            val f = file(path)
            if (f.exists()) f else file("app/$path")
        }
        val storePass = System.getenv("MUSCU_KEYSTORE_PASSWORD")
        val keyAliasEnv = System.getenv("MUSCU_KEY_ALIAS")
        val keyPass = System.getenv("MUSCU_KEY_PASSWORD")

        if (keystoreFile != null && keystoreFile.exists() &&
            !storePass.isNullOrBlank() && !keyAliasEnv.isNullOrBlank() && !keyPass.isNullOrBlank()) {
            create("release") {
                storeFile = keystoreFile
                storePassword = storePass
                keyAlias = keyAliasEnv
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning != null) {
                signingConfig = releaseSigning
            } else if (System.getenv("CI") == "true") {
                throw GradleException("Keystore release manquant en CI : build non signé refusé")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        resources.excludes += setOf("DebugProbesKt.bin", "META-INF/*.version")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.0")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.glance:glance-appwidget:1.1.1")

    implementation("com.garmin:fit:21.214.0")
    // Supprime ces deux lignes si les .jar sont déjà couverts par Maven
    // implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))
    // implementation(fileTree(mapOf("dir" to "../libs", "include" to listOf("*.jar"))))

    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-database")
    implementation("com.google.firebase:firebase-auth")        // nouveau : auth anonyme pour le tchat
    implementation("com.google.firebase:firebase-messaging")   // version gérée par la BoM
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")

    implementation("com.google.android.gms:play-services-location:21.2.0")
}
