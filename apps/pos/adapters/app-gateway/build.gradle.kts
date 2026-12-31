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
    iosSimulatorArm64 {
        val omitGatewayEntitlements = providers.gradleProperty("pos.ios.omitGatewaySimulatorEntitlements")
            .map { it.equals("true", ignoreCase = true) }
            .getOrElse(false)
        if (!omitGatewayEntitlements) {
            binaries.getTest("DEBUG").linkerOpts(
                "-sectcreate",
                "__TEXT",
                "__entitlements",
                rootProject.file("core/security/src/iosTest/resources/simulator-test.entitlements").absolutePath,
            )
        }
    }
    applyDefaultHierarchyTemplate()
    sourceSets {
        // Shared JVM desktop + Android code (client journal engine and LAN composition).
        val jcaMain = create("jcaMain") { dependsOn(commonMain.get()) }
        jvmMain.get().dependsOn(jcaMain)
        androidMain.get().dependsOn(jcaMain)
        commonMain.dependencies {
            api(project(":domain:app-contracts"))
            api(project(":core:database"))
            api(project(":adapters:local-rpc"))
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
            if (rootProject.findProject(":adapters:android-native-files") != null) {
                api(project(":adapters:android-native-files"))
            }
        }
        jvmMain.dependencies {
            implementation(libs.jna)
            implementation(libs.jna.platform)
        }
        commonTest.dependencies {
            implementation(project(":ui:app"))
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.sqlite.bundled)
        }
        iosTest.dependencies {
            implementation(libs.sqlite.bundled)
        }
    }
}
// JVM workflow tests use UI-owned seams and controlled database/security DATA constructors only.
// Include both ordinary main output forms so friendship matches the dependency artifact in use.
evaluationDependsOn(":domain:app-contracts")
evaluationDependsOn(":ui:app")
evaluationDependsOn(":core:database")
evaluationDependsOn(":core:security")
evaluationDependsOn(":adapters:sales-store")
evaluationDependsOn(":adapters:catalog-store")
evaluationDependsOn(":adapters:inventory-store")
val appContractsJvmMain = project(":domain:app-contracts").tasks.named<KotlinCompile>("compileKotlinJvm")
val appContractsJvmJar = project(":domain:app-contracts").tasks.named<Jar>("jvmJar")
val uiAppJvmMain = project(":ui:app").tasks.named<KotlinCompile>("compileKotlinJvm")
val uiAppJvmJar = project(":ui:app").tasks.named<Jar>("jvmJar")
val databaseJvmMain = project(":core:database").tasks.named<KotlinCompile>("compileKotlinJvm")
val databaseJvmJar = project(":core:database").tasks.named<Jar>("jvmJar")
val securityJvmMain = project(":core:security").tasks.named<KotlinCompile>("compileKotlinJvm")
val securityJvmJar = project(":core:security").tasks.named<Jar>("jvmJar")
val salesStoreJvmMain = project(":adapters:sales-store").tasks.named<KotlinCompile>("compileKotlinJvm")
val salesStoreJvmJar = project(":adapters:sales-store").tasks.named<Jar>("jvmJar")
tasks.named<KotlinCompile>("compileTestKotlinJvm") {
    friendPaths.from(appContractsJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(appContractsJvmJar.flatMap { it.archiveFile })
    friendPaths.from(uiAppJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(uiAppJvmJar.flatMap { it.archiveFile })
    friendPaths.from(databaseJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(databaseJvmJar.flatMap { it.archiveFile })
    friendPaths.from(securityJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(securityJvmJar.flatMap { it.archiveFile })
    friendPaths.from(salesStoreJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(salesStoreJvmJar.flatMap { it.archiveFile })
}

// The same shared fixtures compile against Android's test classpath and compile jars.
tasks.named<KotlinCompile>("compileAndroidHostTest") {
    listOf(":domain:app-contracts", ":ui:app", ":core:database", ":core:security").forEach { path ->
        val ownerTasks = project(path).tasks
        friendPaths.from(ownerTasks.named<KotlinCompile>("compileAndroidMain").flatMap { it.destinationDirectory })
        friendPaths.from(ownerTasks.named("bundleAndroidMainClassesToCompileJar").map { it.outputs.files })
    }
}

// The same shared commonTest fixtures also compile against iOS simulator main klibs.
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>("compileTestKotlinIosSimulatorArm64") {
    val friendKlibs = listOf(project.path, ":domain:app-contracts", ":ui:app", ":core:database", ":core:security").map { path ->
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

tasks.withType<Test>().configureEach {
    maxHeapSize = "512m"
    forkEvery = 25
}

// Package exact authoritative frozen design fixtures into JVM test resources and declare them as
// explicit Gradle task inputs (#453) so hosted/isolated JUnit runs and Gradle caching stay exact.
// Fail closed if any required frozen design fixture is absent from the checkout or hosted stage.
val frozenGatewayDesignPaths = listOf(
    "qa/pos/designs/immutable-sales-documents/fixtures.json",
    "qa/pos/designs/report-rpc-workflow/fixtures.json",
    "qa/pos/designs/return-rights-authoring-v1/fixtures.json",
    "qa/pos/designs/warehouse-rpc-workflow/fixtures.json",
)
val repoRootDir = rootDir.parentFile.parentFile
val frozenGatewayDesignFiles = frozenGatewayDesignPaths.map { rel -> rel to File(repoRootDir, rel) }
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("jvmTestProcessResources") {
    doFirst {
        val missing = frozenGatewayDesignFiles.filterNot { (_, file) -> file.isFile }.map { it.first }
        check(missing.isEmpty()) {
            "Missing required authoritative frozen gateway design fixtures (#453): $missing"
        }
    }
    frozenGatewayDesignFiles.forEach { (rel, file) ->
        from(file) {
            into(File(rel).parent)
        }
    }
}
tasks.named<Test>("jvmTest") {
    doFirst {
        val missing = frozenGatewayDesignFiles.filterNot { (_, file) -> file.isFile }.map { it.first }
        check(missing.isEmpty()) {
            "Missing required authoritative frozen gateway design fixtures (#453): $missing"
        }
    }
    inputs.files(frozenGatewayDesignFiles.map { it.second })
        .withPropertyName("frozenGatewayDesignFixtures")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    listOf(
        "pos.capacity.profile",
        "pos.source.revision",
        "pos.capacity.enforceProvisionalTargets",
        "pos.capacity.minCashiers",
    ).forEach { prop ->
        val value = providers.systemProperty(prop).orNull
        inputs.property("sysProp.$prop", value ?: "")
        if (value != null) {
            systemProperty(prop, value)
        }
    }
}

// Desktop Master setup E2E reuses the core:security Linux test doubles (self-authored, not independent).
val securityJvmTest = project(":core:security").tasks.named<KotlinCompile>("compileTestKotlinJvm")
val catalogStoreJvmMain = project(":adapters:catalog-store").tasks.named<KotlinCompile>("compileKotlinJvm")
val catalogStoreJvmJar = project(":adapters:catalog-store").tasks.named<Jar>("jvmJar")
val inventoryStoreJvmMain = project(":adapters:inventory-store").tasks.named<KotlinCompile>("compileKotlinJvm")
val inventoryStoreJvmJar = project(":adapters:inventory-store").tasks.named<Jar>("jvmJar")
dependencies { add("jvmTestImplementation", files(securityJvmTest.flatMap { it.destinationDirectory })) }
tasks.named<KotlinCompile>("compileTestKotlinJvm") {
    friendPaths.from(securityJvmTest.flatMap { it.destinationDirectory })
    friendPaths.from(catalogStoreJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(catalogStoreJvmJar.flatMap { it.archiveFile })
    friendPaths.from(inventoryStoreJvmMain.flatMap { it.destinationDirectory })
    friendPaths.from(inventoryStoreJvmJar.flatMap { it.archiveFile })
}
providers.gradleProperty("ukkera.ios.simulator.udid").orNull?.takeIf { it.isNotBlank() }?.let { udid ->
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        device.set(udid)
        standalone.set(false)
    }
}
