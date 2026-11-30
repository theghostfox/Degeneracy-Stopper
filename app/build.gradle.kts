plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val propVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
val propVersionName = (project.findProperty("versionName") as String?)
    ?: ((project.findProperty("APP_BASE_VERSION") as String?)?.let { "$it.0" } ?: "1.0.0")

val keystorePath = System.getenv("KEYSTORE_FILE")
val hasReleaseSigning = !keystorePath.isNullOrBlank() && file(keystorePath).exists()

android {
    namespace = "com.example.stopper"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.stopper"
        minSdk = 26
        targetSdk = 35
        versionCode = propVersionCode
        versionName = propVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
