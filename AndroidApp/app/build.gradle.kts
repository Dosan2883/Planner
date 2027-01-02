plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val configuredServerUrl = (
    providers.gradleProperty("plannerServerUrl").orNull
        ?: System.getenv("PLANNER_DEFAULT_SERVER_URL")
        ?: "http://10.0.2.2:5050"
    ).trim().trimEnd('/')

val releaseKeystorePath = (providers.gradleProperty("plannerKeystorePath").orNull
    ?: System.getenv("PLANNER_KEYSTORE_PATH"))?.trim()
val releaseKeystorePassword = (providers.gradleProperty("plannerKeystorePassword").orNull
    ?: System.getenv("PLANNER_KEYSTORE_PASSWORD"))?.trimEnd('\r', '\n')
val releaseKeyAlias = (providers.gradleProperty("plannerKeyAlias").orNull
    ?: System.getenv("PLANNER_KEY_ALIAS"))?.trim()
val releaseKeyPassword = (providers.gradleProperty("plannerKeyPassword").orNull
    ?: System.getenv("PLANNER_KEY_PASSWORD"))?.trimEnd('\r', '\n')

android {
    namespace = "com.example.planner"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.planner"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "DEFAULT_SERVER_BASE_URL", "\"${configuredServerUrl.replace("\"", "\\\"")}\"")
    }

    signingConfigs {
        if (!releaseKeystorePath.isNullOrBlank() &&
            !releaseKeystorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank()
        ) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val releaseUrl = configuredServerUrl.takeIf { it.startsWith("https://", ignoreCase = true) } ?: "https://localhost"
            buildConfigField("String", "DEFAULT_SERVER_BASE_URL", "\"${releaseUrl.replace("\"", "\\\"")}\"")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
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
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
