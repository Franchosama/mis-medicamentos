plugins {
    id("com.android.application")
}

android {
    namespace = "com.medicamentos.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.franchosama.mismedicamentos"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    flavorDimensions += "dist"
    productFlavors {
        create("local") {
            dimension = "dist"
            applicationId = "com.medicamentos.app"
        }
        create("play") {
            dimension = "dist"
            applicationId = "com.franchosama.mismedicamentos"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
}

dependencies {
    "playImplementation"("com.android.billingclient:billing:7.1.1")
}
