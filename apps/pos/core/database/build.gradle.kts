import java.io.File
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.room3)
    alias(libs.plugins.ksp)
}

kotlin {
    explicitApi()
    jvmToolchain(21)
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    android {
        namespace = "com.ukkera.pos.database"
        compileSdk = 37
        minSdk = 24
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64()
    // Preserve iosMain while adding the shared JVM/Android self-owned Master branch.
    applyDefaultHierarchyTemplate()
    // Shared host-owner identity: Android actual is android.app.Application.
    compilerOptions.freeCompilerArgs.add("-Xexpect-actual-classes")
    sourceSets {
        val jcaMain = create("jcaMain") { dependsOn(commonMain.get()) }
        jvmMain.get().dependsOn(jcaMain)
        androidMain.get().dependsOn(jcaMain)
        commonMain.dependencies {
            api(project(":core:types"))
            api(project(":core:security"))
            api(project(":core:recovery"))
            api(libs.p2pkit.rpc)
            api(libs.room3.runtime)
            implementation(libs.sqlite.bundled)
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
            implementation(libs.datetime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            // Real software-key signatures for the Linux-only genuine process fixture.
            implementation(libs.bouncycastle.provider)
            // Test-only official JVM manual endpoint/provisioning used by the DR-A09
            // in-memory transport harness. No production dependency is added.
            implementation("io.github.p2pkit:p2p-network-provisioning-desktop:${libs.versions.p2pkit.get()}")
            // Test-only reverse edge: exercise the public typed handler through
            // real SQLite, not its internal pure-test seams. Production has no
            // database -> business-domain dependency.
            implementation(project(":adapters:sales-store"))
            implementation(project(":adapters:inventory-store"))
            implementation(project(":adapters:catalog-store"))
            // Test-only reverse edge: real grouped auth/Room -> public client root and
            // encrypted journals. No production database -> application dependency.
            implementation(project(":adapters:app-gateway"))
            implementation(project(":ui:app"))
            // Test-only reverse edge for the production authentication wire codecs.
            // Native RPC owners/registration are not constructed by this harness.
            implementation(project(":adapters:local-rpc"))
        }
    }
}
dependencies {
    add("kspJvm", libs.room3.compiler)
    // The migration qualification database is test-only and must be generated
    // by the actual Room processor, not a handwritten imitation.
    add("kspJvmTest", libs.room3.compiler)
    add("kspAndroid", libs.room3.compiler)
    add("kspIosArm64", libs.room3.compiler)
    add("kspIosSimulatorArm64", libs.room3.compiler)
}
room3 { schemaDirectory("$projectDir/schemas") }
// JVM tests exercise the real protected lifecycle service, whose production composition
// exposes module-internal security constructors. This is test-source friendship only; no
// production dependency or accepting runtime provider is added.
evaluationDependsOn(":core:security")
val securityJvmMain = project(":core:security").tasks.named<KotlinCompile>("compileKotlinJvm")
val securityJvmJar = project(":core:security").tasks.named<Jar>("jvmJar")
tasks.named<KotlinCompile>("compileTestKotlinJvm") {
    friendPaths.from(securityJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(securityJvmJar.flatMap { it.archiveFile })
}
// Test-source friendship permits the unchanged production codecs only; it adds no
// public runtime seam and supplies no native admission or original owner.
evaluationDependsOn(":adapters:local-rpc")
val localRpcJvmMain = project(":adapters:local-rpc").tasks.named<KotlinCompile>("compileKotlinJvm")
val localRpcJvmJar = project(":adapters:local-rpc").tasks.named<Jar>("jvmJar")
tasks.named<KotlinCompile>("compileTestKotlinJvm") {
    friendPaths.from(localRpcJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(localRpcJvmJar.flatMap { it.archiveFile })
}
// The genuine multi-process fixture reuses internal native journal composition.
// Configure after evaluation: app-gateway already evaluates database, so an
// evaluationDependsOn in the other direction would form a configuration cycle.
// Friendship applies only to tests and supplies no production acquisition seam.
gradle.projectsEvaluated {
    val gatewayJvmMain = project(":adapters:app-gateway").tasks.named<KotlinCompile>("compileKotlinJvm")
    val gatewayJvmJar = project(":adapters:app-gateway").tasks.named<Jar>("jvmJar")
    val uiAppJvmMain = project(":ui:app").tasks.named<KotlinCompile>("compileKotlinJvm")
    val uiAppJvmJar = project(":ui:app").tasks.named<Jar>("jvmJar")
    tasks.named<KotlinCompile>("compileTestKotlinJvm") {
        friendPaths.from(gatewayJvmMain.flatMap { it.destinationDirectory })
        friendPaths.from(gatewayJvmJar.flatMap { it.archiveFile })
        friendPaths.from(uiAppJvmMain.flatMap { it.destinationDirectory })
        friendPaths.from(uiAppJvmJar.flatMap { it.archiveFile })
    }
}
tasks.withType<Test>().configureEach {
    maxHeapSize = "256m"
    doFirst { systemProperty("ukkera.test.runtime.classpath", classpath.asPath) }
}
// Test-only: the desktop Master installation check reuses core:security's Linux POSIX/software-key
// stand-ins for the Windows/macOS OS seams. No production dependency or provider is added.
val securityJvmTest = project(":core:security").tasks.named<KotlinCompile>("compileTestKotlinJvm")
dependencies { add("jvmTestImplementation", files(securityJvmTest.flatMap { it.destinationDirectory })) }
tasks.named<KotlinCompile>("compileTestKotlinJvm") {
    friendPaths.from(securityJvmTest.flatMap { it.destinationDirectory })
}

// Explicit Linux namespace tests using the pinned SDK and two genuine Client processes.
listOf("Confirmed", "Incomplete").forEach { outcome ->
    tasks.register<JavaExec>("lanSdkRetirement${outcome}Supporting") {
        group = "verification"
        description = "Observe ${outcome.lowercase()} teardown on the exact original authenticated SDK socket"
        dependsOn("jvmTestClasses")
        val compilation = kotlin.targets.getByName("jvm").compilations.getByName("test")
        classpath = files(compilation.output.allOutputs, compilation.runtimeDependencyFiles)
        mainClass.set("com.ukkera.pos.database.LanGenuineProcessExecutor")
        maxHeapSize = "256m"
        jvmArgs("-XX:ActiveProcessorCount=2", "-Djava.io.tmpdir=/var/tmp")
        systemProperty("ukkera.lan.singleNic", "true")
        systemProperty("ukkera.lan.exactPhysicalSessionSupporting", "true")
        systemProperty("ukkera.lan.sdkRetirementFaultSupporting", outcome.uppercase())
        args(rootProject.file("../../qa/pos/lan-sdk-retirement-${outcome.lowercase()}-supporting-v1.json").absolutePath)
        environment("POS_DISPOSABLE_TCP_NAMESPACE", "true")
    }
}

// Explicit Linux-only supporting integration; never part of ordinary tests/builds.
tasks.register<JavaExec>("lanSessionMoveSupporting") {
    group = "verification"
    description = "Move the same employee between two genuinely paired UI gateways"
    dependsOn("jvmTestClasses")
    val compilation = kotlin.targets.getByName("jvm").compilations.getByName("test")
    classpath = files(compilation.output.allOutputs, compilation.runtimeDependencyFiles)
    mainClass.set("com.ukkera.pos.database.LanGenuineProcessExecutor")
    maxHeapSize = "256m"
    jvmArgs("-XX:ActiveProcessorCount=2", "-Djava.io.tmpdir=/var/tmp")
    systemProperty("ukkera.lan.singleNic", "true")
    systemProperty("ukkera.lan.sessionMoveSupporting", "true")
    args(rootProject.file("../../qa/pos/lan-session-move-supporting-v1.0.1.json").absolutePath)
    environment("POS_DISPOSABLE_TCP_NAMESPACE", "true")
}

// The synthetic close fault keeps the original lease for the rest of this separate JVM.
tasks.register<JavaExec>("ownedRoomCloseFailureSupporting") {
    group = "verification"
    description = "Verify the shared Master keeps ownership after an unconfirmed native close"
    dependsOn("jvmTestClasses")
    val compilation = kotlin.targets.getByName("jvm").compilations.getByName("test")
    classpath = files(compilation.output.allOutputs, compilation.runtimeDependencyFiles)
    mainClass.set("com.ukkera.pos.database.OwnedRoomStartupNativeSupportingTest")
    maxHeapSize = "256m"
    jvmArgs("-XX:ActiveProcessorCount=2", "-Djava.io.tmpdir=/var/tmp")
}

// Explicit Linux-only supporting integration; never part of ordinary tests/builds.
// The caller supplies the completed synthetic RUI fixture and a new evidence directory.
tasks.register<Exec>("deviceTrustColdSupporting") {
    group = "verification"
    description = "Existing-only native/SDK device-trust cold qualification on a preserved synthetic RUI fixture"
    dependsOn("jvmTestClasses")
    doFirst {
        val stage = providers.gradleProperty("posDeviceTrustColdStage").get()
        require(stage in setOf("readmitted", "withdrawn", "wrong-sdk", "missing-sdk"))
        val compilation = kotlin.targets.getByName("jvm").compilations.getByName("test")
        commandLine(
            "python3", rootProject.file("../../scripts/pos/run_device_trust_cold_supporting.py").absolutePath,
            "--java", File(System.getProperty("java.home"), "bin/java").absolutePath,
            "--classpath", files(compilation.output.allOutputs, compilation.runtimeDependencyFiles).asPath,
            "--mapping", rootProject.file("../../qa/pos/device-trust-cold-supporting-v1.0.1.json").absolutePath,
            "--root", providers.gradleProperty("posDeviceTrustColdRoot").get(),
            "--evidence", providers.gradleProperty("posDeviceTrustColdEvidence").get(),
            "--stage", stage,
        )
    }
}
providers.gradleProperty("ukkera.ios.simulator.udid").orNull?.takeIf { it.isNotBlank() }?.let { udid ->
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        device.set(udid)
        standalone.set(false)
    }
}
// Test-only iOS simulator friendship: allows iosTest to reuse core:security's simulator-only
// namespace fixture without exposing any fixture constructor in production public API (#462).
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>("compileTestKotlinIosSimulatorArm64") {
    val friendKlibs = listOf(project.path, ":core:security").map { path ->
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
