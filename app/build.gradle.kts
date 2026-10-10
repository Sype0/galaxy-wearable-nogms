plugins {
    id("com.android.application")
}

val versionCodeProp = (project.findProperty("wearnogms.versionCode") as String?)?.toInt() ?: 1
val versionNameProp = (project.findProperty("wearnogms.versionName") as String?) ?: "0.1.0"

android {
    namespace = "io.github.sype0.wearnogms"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.sype0.wearnogms"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeProp
        versionName = versionNameProp
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Unsigned on purpose: the APK is signed on the phone with apksigner.
            signingConfig = null
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
}
