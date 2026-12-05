plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Juegos de Letras: juegos con las letras que elija el niño desde la propia app.
android {
    namespace = "com.estrella.juegosletras"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.estrella.juegosletras"
        minSdk = 26
        targetSdk = 34
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = runNumber
        versionName = "1.$runNumber"
        setProperty("archivesBaseName", "JuegosLetras")  // el APK se llama JuegosLetras-debug.apk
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
