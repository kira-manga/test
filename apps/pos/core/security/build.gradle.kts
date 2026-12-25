import java.io.File
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    explicitApi()
    jvmToolchain(21)
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    android {
        namespace = "com.ukkera.pos.security"
        compileSdk = 37
        minSdk = 24
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64 {
        binaries.getTest("DEBUG").linkerOpts(
            "-sectcreate",
            "__TEXT",
            "__entitlements",
            rootProject.file("core/security/src/iosTest/resources/simulator-test.entitlements").absolutePath,
        )
    }
    // Preserve iosMain actuals while adding the separate JVM/Android JCA branch.
    applyDefaultHierarchyTemplate()
    sourceSets {
        val jcaMain by creating {
            dependsOn(commonMain.get())
            // Direct RFC8032 primitives; no global JCA provider replacement. The supported
            // Android baseline does not guarantee platform Ed25519 for company publication.
            dependencies { implementation(libs.sqlite.bundled); implementation(libs.bouncycastle.provider) }
        }
        jvmMain.get().dependsOn(jcaMain)
        androidMain.get().dependsOn(jcaMain)
        commonMain.dependencies {
            api(project(":core:types"))
            api(libs.p2pkit.core)
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
            implementation(libs.datetime)
        }
        androidMain.dependencies {
            if (rootProject.findProject(":adapters:android-native-files") != null) {
                api(project(":adapters:android-native-files"))
            }
            implementation(libs.p2pkit.lan)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        iosMain.dependencies {
            implementation(libs.cryptography.core)
            implementation(libs.cryptography.provider.cryptokit)
        }
        jvmMain.dependencies { implementation(libs.jna); implementation(libs.jna.platform); implementation(libs.p2pkit.lan) }
        jvmTest.dependencies { implementation(kotlin("test-junit")) }
    }
}
tasks.withType<Test>().configureEach { maxHeapSize = "256m" }
providers.gradleProperty("ukkera.ios.simulator.udid").orNull?.takeIf { it.isNotBlank() }?.let { udid ->
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        device.set(udid)
        standalone.set(false)
    }
}
