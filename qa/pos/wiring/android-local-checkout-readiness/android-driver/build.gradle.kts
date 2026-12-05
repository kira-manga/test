plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.ukkera.pos.independentqa.alcr"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.ukkera.pos.independentqa.alcr"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1-frozen-wiring"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = null
        }
    }
}

dependencies {
    implementation(project(":ui:app"))
    implementation(libs.coroutines.core)
}
