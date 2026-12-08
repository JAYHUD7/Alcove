import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing: the key lives OUTSIDE the project (../alcove-signing/), never next to the code.
// Lose it and installed copies can't be updated, so keep a backup. Without it, release builds come out unsigned.
val signingProps: Properties? = rootProject.file("../alcove-signing/signing.properties").takeIf { it.isFile }?.let { f ->
    Properties().also { p -> f.inputStream().use { p.load(it) } }
}

android {
    namespace = "app.alcove"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.alcove"
        minSdk = 30
        targetSdk = 35
        versionCode = 8
        versionName = "1.4.0"
    }

    signingConfigs {
        if (signingProps != null) create("release") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (signingProps != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Zero third-party dependencies on purpose: plain android.app.Activity + system WebView.
