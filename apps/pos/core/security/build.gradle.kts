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
        val jcaMain = create("jcaMain") {
            dependsOn(commonMain.get())
            // Direct RFC8032 primitives; no global JCA provider replacement. The supported
            // Android baseline does not guarantee platform Ed25519 for company publication.
            dependencies {
                implementation(libs.sqlite.bundled)
                implementation(libs.bouncycastle.provider)
                implementation(libs.p2pkit.lan)
            }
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
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        iosMain.dependencies {
            implementation(libs.cryptography.core)
            implementation(libs.cryptography.provider.cryptokit)
        }
        jvmMain.dependencies { implementation(libs.jna); implementation(libs.jna.platform) }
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
