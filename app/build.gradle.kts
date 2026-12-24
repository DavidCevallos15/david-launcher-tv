plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.davidcevallos.launchertv"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.davidcevallos.launchertv"
        minSdk = 21
        targetSdk = 34
        versionCode = 11
        versionName = "0.9.0-beta.1"
    }

    // Firma de release estable (la misma en cada versión, para que las actualizaciones se instalen encima).
    // En CI viene de los secretos del repo; en local, de variables de entorno. Sin ellas, se firma con debug.
    val releaseStore = System.getenv("RELEASE_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = releaseStore
            storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("RELEASE_KEY_ALIAS")
            keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// Sin dependencias de AndroidX: framework puro + Kotlin stdlib + protocolo propio :remote-core.
// Menos clases cargadas = menos RAM en un TV con 1.5–2 GB.
dependencies {
    implementation(project(":remote-core"))
}
