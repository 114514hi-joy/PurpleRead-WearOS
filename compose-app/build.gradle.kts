import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreProps = Properties()
val keystorePropsFile = rootProject.file("keystore.properties")
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}
val customStorePath: String? = keystoreProps.getProperty("storeFile")
    ?: System.getenv("PURPLE_KEYSTORE_PATH")
    ?: rootProject.file("purplereader-debug.p12").takeIf { it.exists() }?.absolutePath

android {
    namespace = "com.gemini.purplereader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gemini.purplereader"
        minSdk = 25
        targetSdk = 35
        versionCode = 19
        versionName = "2.6.0-compose"

        ndk {
            abiFilters.add("armeabi-v7a")
        }
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("src/main/AndroidManifest.xml")
            kotlin.srcDirs("src/main/kotlin")
            java.srcDirs("src/main/java")
            res.srcDirs("../res")
            assets.srcDirs("../assets")
            jniLibs.srcDirs("../lib")
        }
    }

    signingConfigs {
        if (customStorePath != null && file(customStorePath).exists()) {
            create("purpleRelease") {
                storeFile = file(customStorePath)
                storeType = keystoreProps.getProperty("storeType")
                    ?: System.getenv("PURPLE_KEYSTORE_TYPE")
                    ?: "PKCS12"
                storePassword = keystoreProps.getProperty("storePassword")
                    ?: System.getenv("PURPLE_KEYSTORE_PASS")
                    ?: "android"
                keyAlias = keystoreProps.getProperty("keyAlias")
                    ?: System.getenv("PURPLE_KEY_ALIAS")
                    ?: "purplereader"
                keyPassword = keystoreProps.getProperty("keyPassword")
                    ?: System.getenv("PURPLE_KEY_PASS")
                    ?: "android"
            }
        }
    }

    val activeSigning = signingConfigs.findByName("purpleRelease") ?: signingConfigs.getByName("debug")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        debug {
            signingConfig = activeSigning
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = activeSigning
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(files("../libs/jsoup-1.18.1.jar"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui:1.8.2")
    implementation("androidx.compose.foundation:foundation:1.8.2")
    implementation("androidx.compose.animation:animation:1.8.2")
    implementation("androidx.compose.material:material-icons-extended:1.7.7")
    implementation("androidx.wear.compose:compose-material3:1.5.6")
    implementation("androidx.wear.compose:compose-foundation:1.5.6")
    implementation("androidx.wear.compose:compose-navigation:1.5.6")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
}
