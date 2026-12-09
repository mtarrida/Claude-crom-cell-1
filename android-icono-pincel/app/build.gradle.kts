plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.iconopincel.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.iconopincel.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "1.3"
    }

    // Clave fija incluida en el proyecto (app personal) para que cada APK nuevo
    // se instale como actualización del anterior.
    signingConfigs {
        create("fixed") {
            storeFile = file("iconopincel.keystore")
            storePassword = "iconopincel"
            keyAlias = "iconopincel"
            keyPassword = "iconopincel"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
        debug {
            signingConfig = signingConfigs.getByName("fixed")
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
