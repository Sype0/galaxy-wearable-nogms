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

    val ksFile = System.getenv("WEARNOGMS_KEYSTORE_FILE")
    if (ksFile != null) {
        signingConfigs {
            create("release") {
                storeFile = file(ksFile)
                storePassword = System.getenv("WEARNOGMS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WEARNOGMS_KEY_ALIAS") ?: "wearnogms"
                keyPassword = System.getenv("WEARNOGMS_KEY_PASSWORD") ?: System.getenv("WEARNOGMS_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed on CI from the KEYSTORE_BASE64 secret; unsigned when no keystore is given.
            signingConfig = if (ksFile != null) signingConfigs.getByName("release") else null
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
