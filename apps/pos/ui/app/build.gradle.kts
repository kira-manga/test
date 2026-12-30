import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    android {
        namespace = "com.ukkera.pos.app"
        compileSdk = 37
        minSdk = 24
        androidResources.enable = true
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":ui:design-system"))
            api(project(":core:types"))
            // Public local-administration UI contracts expose bounded security projections.
            api(project(":core:security"))
            // Public catalog drafts share the exact domain unit/conversion values.
            api(project(":domain:catalog"))
            // Pure-Kotlin UI/gateway contracts shared cleanly with adapters without inverting UI.
            api(project(":domain:app-contracts"))
            // Public NavKey exposes Compose runtime; export the already pinned runtime alignment.
            api(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            api(compose.components.resources)
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
            implementation(libs.navigation3.ui)
            // Public AppRoute implements NavKey; typed production gateways consume those routes.
            api(libs.navigation3.runtime)
            implementation(libs.lifecycle.viewmodel.navigation3)
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            // Desktop lifecycle/session cleanup runs on the actual Swing UI dispatcher.
            implementation(libs.coroutines.swing)
            // Actual macOS geteuid/extended-ACL and Windows volume/kernel-file observations.
            implementation(libs.jna)
        }
        getByName("androidHostTest").dependencies {
            runtimeOnly(libs.coroutines.swing)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.compose.ui.test.junit4)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.ukkera.pos.app.resources"
    generateResClass = always
}

tasks.withType<Test>().configureEach { maxHeapSize = "256m" }

// AGP assigns the host test's classpath during variant configuration. Replace the
// Looper-dependent dispatcher on that host JVM after the classpath is assigned.
gradle.projectsEvaluated {
    tasks.named<Test>("testAndroidHostTest") {
        classpath = classpath.filter { !it.name.startsWith("kotlinx-coroutines-android-") }
    }
}
