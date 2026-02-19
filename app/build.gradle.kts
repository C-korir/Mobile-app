// 1. PLUGINS BLOCK AT THE VERY TOP
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // Kotlin serialization for @Serializable support
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.23"
}

// 2. ANDROID BLOCK
android {
    namespace = "com.example.zu"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.zu"
        minSdk = 26 // Required for modern libraries
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    // 3. COMPILE OPTIONS AND KOTLIN OPTIONS
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }

    // 4. PACKAGING OPTIONS (IMPORTANT FOR SUPABASE/KTOR)
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// 5. DEPENDENCIES BLOCK
dependencies {
    // Core Android dependencies
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    // For M-Pesa API calls (Networking)
    implementation("com.github.kittinunf.fuel:fuel:2.3.1")
    implementation("com.github.kittinunf.fuel:fuel-coroutines:2.3.1")
    implementation("com.github.kittinunf.fuel:fuel-json:2.3.1")

    // Kotlin serialization (used by supabase models and our data classes)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.0")

    // Supabase for database
    implementation("io.supabase.kt:gotrue-kt:2.2.0")
    implementation("io.supabase.kt:postgrest-kt:2.2.0")
    implementation("io.ktor:ktor-client-android:2.3.8")

    // Testing dependencies
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}