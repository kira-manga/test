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
    iosSimulatorArm64()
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
            api(project(":adapters:android-native-files"))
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
tasks.matching { it.name == "linkDebugTestIosSimulatorArm64" }.configureEach {
    doLast {
        if (System.getProperty("os.name").lowercase().contains("mac")) {
            val exe = (this as org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink).outputFile.get()
            val plist = File(exe.parentFile, "simulator-test.entitlements")
            plist.writeText(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                    <key>application-identifier</key>
                    <string>TEAM123456.com.ukkera.pos.local</string>
                    <key>keychain-access-groups</key>
                    <array>
                        <string>TEAM123456.com.ukkera.pos.local</string>
                    </array>
                </dict>
                </plist>
                """.trimIndent() + "\n",
            )
            val proc = ProcessBuilder(
                "codesign", "--force", "--sign", "-",
                "--identifier", "com.ukkera.pos.local",
                "--entitlements", plist.absolutePath,
                exe.absolutePath,
            ).inheritIO().start()
            check(proc.waitFor() == 0) { "codesign failed for iOS simulator test binary: ${exe.absolutePath}" }
        }
    }
}
