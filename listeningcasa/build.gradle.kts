plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Listening: Helping at home y Daily actions (ejercicios de listening para 5.º EPO), app aparte.
android {
    namespace = "com.estrella.listeningcasa"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.estrella.listeningcasa"
        minSdk = 26
        targetSdk = 34
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = runNumber
        versionName = "1.$runNumber"
        setProperty("archivesBaseName", "ListeningCasa")  // el APK se llama ListeningCasa-debug.apk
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
