plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Juegos para entender, expresarse, recordar y jugar con otros. App aparte.
android {
    namespace = "com.estrella.superpoderes"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.estrella.superpoderes"
        minSdk = 26
        targetSdk = 34
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = runNumber
        versionName = "1.$runNumber"
        setProperty("archivesBaseName", "MisSuperpoderes")  // el APK se llama MisSuperpoderes-debug.apk
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("../app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

