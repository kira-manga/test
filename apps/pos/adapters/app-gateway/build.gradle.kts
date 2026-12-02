import java.io.File
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}
kotlin {
    explicitApi()
    compilerOptions.freeCompilerArgs.add("-Xexpect-actual-classes")
    jvmToolchain(21)
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    android {
        namespace = "com.ukkera.pos.app.gateway"
        compileSdk = 37
        minSdk = 24
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64()
    applyDefaultHierarchyTemplate()
    sourceSets {
        // Shared JVM desktop + Android code (client journal engine and LAN composition).
        val jcaMain by creating { dependsOn(commonMain.get()) }
        jvmMain.get().dependsOn(jcaMain)
        androidMain.get().dependsOn(jcaMain)
        jcaMain.dependencies { api(project(":adapters:local-rpc")) }
        commonMain.dependencies {
            api(project(":ui:app"))
            api(project(":core:database"))
            api(project(":adapters:recovery-store"))
            implementation(project(":adapters:catalog-store"))
            implementation(project(":adapters:sales-store"))
            implementation(project(":adapters:inventory-store"))
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
            api(libs.p2pkit.lan)
            api(libs.p2pkit.rpc)
        }
        androidMain.dependencies {
            api(project(":adapters:local-rpc"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        jvmTest.dependencies { implementation(kotlin("test-junit")) }
    }
}
// JVM workflow tests use UI-owned seams and controlled database/security DATA constructors only.
// Include both ordinary main output forms so friendship matches the dependency artifact in use.
evaluationDependsOn(":ui:app")
evaluationDependsOn(":core:database")
evaluationDependsOn(":core:security")
val uiAppJvmMain = project(":ui:app").tasks.named<KotlinCompile>("compileKotlinJvm")
val uiAppJvmJar = project(":ui:app").tasks.named<Jar>("jvmJar")
val databaseJvmMain = project(":core:database").tasks.named<KotlinCompile>("compileKotlinJvm")
val databaseJvmJar = project(":core:database").tasks.named<Jar>("jvmJar")
val securityJvmMain = project(":core:security").tasks.named<KotlinCompile>("compileKotlinJvm")
val securityJvmJar = project(":core:security").tasks.named<Jar>("jvmJar")
tasks.named<KotlinCompile>("compileTestKotlinJvm") {
    friendPaths.from(uiAppJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(uiAppJvmJar.flatMap { it.archiveFile })
    friendPaths.from(databaseJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(databaseJvmJar.flatMap { it.archiveFile })
    friendPaths.from(securityJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(securityJvmJar.flatMap { it.archiveFile })
}

// The same shared fixtures compile against Android's test classpath and compile jars.
tasks.named<KotlinCompile>("compileAndroidHostTest") {
    listOf(":ui:app", ":core:database", ":core:security").forEach { path ->
        val ownerTasks = project(path).tasks
        friendPaths.from(ownerTasks.named<KotlinCompile>("compileAndroidMain").flatMap { it.destinationDirectory })
        friendPaths.from(ownerTasks.named("bundleAndroidMainClassesToCompileJar").map { it.outputs.files })
    }
}

// The same shared commonTest fixtures also compile against iOS simulator main klibs.
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>("compileTestKotlinIosSimulatorArm64") {
    val friendKlibs = listOf(project.path, ":ui:app", ":core:database", ":core:security").map { path ->
        val compileMain = project(path).tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>(
            "compileKotlinIosSimulatorArm64",
        )
        dependsOn(compileMain)
        compileMain.flatMap { it.outputFile }
    }
    compilerOptions.freeCompilerArgs.addAll(
        providers.provider {
            listOf("-friend-modules", friendKlibs.joinToString(File.pathSeparator) { it.get().absolutePath })
        },
    )
}

tasks.withType<Test>().configureEach { maxHeapSize = "256m" }

// Desktop Master setup E2E reuses the core:security Linux test doubles (self-authored, not independent).
val securityJvmTest = project(":core:security").tasks.named<KotlinCompile>("compileTestKotlinJvm")
dependencies { add("jvmTestImplementation", files(securityJvmTest.flatMap { it.destinationDirectory })) }
tasks.named<KotlinCompile>("compileTestKotlinJvm") { friendPaths.from(securityJvmTest.flatMap { it.destinationDirectory }) }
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
