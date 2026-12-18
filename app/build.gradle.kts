plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// GitHub Actions pasa -PappVersionCode=<número de ejecución>; en local vale 1.
val appVersionCode = (findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.caribbeanpr.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.caribbeanpr.app"
        minSdk = 24
        targetSdk = 35
        versionCode = appVersionCode
        versionName = "1.0.$appVersionCode"
        buildConfigField("String", "GITHUB_REPO", "\"baskettv23/CaribbeanPR\"")
    }

    // Firma fija: GitHub Actions crea keystore/caribbeanpr.jks desde el secreto CPR_KEYSTORE_BASE64.
    // Sin ese secreto se usa la firma de depuración (válida para probar, pero cada compilación cambia de llave).
    val releaseKeystore = rootProject.file("keystore/caribbeanpr.jks")
    val hasReleaseKey = releaseKeystore.exists() && !System.getenv("CPR_STORE_PASSWORD").isNullOrBlank()
    signingConfigs {
        if (hasReleaseKey) {
            create("caribbean") {
                storeFile = releaseKeystore
                storePassword = System.getenv("CPR_STORE_PASSWORD")
                keyAlias = System.getenv("CPR_KEY_ALIAS") ?: "caribbeanpr"
                keyPassword = System.getenv("CPR_KEY_PASSWORD") ?: System.getenv("CPR_STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("caribbean") else signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":player"))
    implementation(project(":iptv"))
    implementation(project(":tmdb"))
    implementation(project(":torbox"))
    implementation(project(":realdebrid"))
    implementation(project(":updater"))
    implementation(project(":addons"))
    implementation(project(":torrent"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
}
