// Top-level build file configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "8.4.0" apply false // Use your Android Gradle Plugin version
    id("org.jetbrains.kotlin.android") version "1.9.23" apply false // Use your Kotlin version
}
dependencies {
    implementation 'androidx.recyclerview:recyclerview:1.3.2'
    implementation 'androidx.cardview:cardview:1.0.0'
}