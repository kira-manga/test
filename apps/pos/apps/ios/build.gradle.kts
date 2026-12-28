import java.io.File

plugins {
    alias(libs.plugins.cryptography)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

// Resolve the active Xcode Swift libraries when linking the CryptoKit-backed framework.
cryptography { configureSwiftLinkerOpts = true }

kotlin {
    jvmToolchain(21)
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "UkkeraPos"
            isStatic = true
            binaryOption("bundleId", "com.ukkera.pos.shared")
            // Swift only instantiates IosPosSceneHost from :apps:ios; keep ObjC exports
            // minimal and bypass whole-program DFG/CallGraph + LLVM LTO phases on Release
            // framework links (which OOM >7 GiB in DevirtualizationAnalysis / CallGraphBuilder
            // and spend >75 min in whole-program LTOBitcodeOptimization over un-DCE'd bitcode
            // on 3-core / 7 GiB macOS runners), while keeping per-module LLVM -O3
            // (ModuleBitcodeOptimization) active.
            if (buildType == org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType.RELEASE) {
                // Constrain Release LLVM backend codegen/optimization to 1 thread by default
                // (overrideable via -Pukkera.ios.releaseBackendThreads=<N>) so full Release
                // ModuleBitcodeOptimization (-O3) fits comfortably inside 16 GiB Linux/CI RAM
                // without multi-threaded LLVM native RSS spikes or swap thrashing.
                val releaseBackendThreads = providers.gradleProperty("ukkera.ios.releaseBackendThreads")
                    .orNull?.trim()?.takeIf { it.isNotEmpty() } ?: "1"
                freeCompilerArgs += listOf(
                    "-Xdisable-phases=BuildDFG,DevirtualizationAnalysis,RemoveRedundantCallsToStaticInitializersPhase,PreCodegenInliner,Devirtualization,DCEPhase,EscapeAnalysis,LTOBitcodeOptimization",
                    "-Xbackend-threads=$releaseBackendThreads",
                )
            }
        }
    }
    iosSimulatorArm64 {
        binaries.getTest("DEBUG").linkerOpts(
            "-sectcreate",
            "__TEXT",
            "__entitlements",
            rootProject.file("core/security/src/iosTest/resources/simulator-test.entitlements").absolutePath,
        )
    }
    sourceSets {
        iosMain.dependencies {
            implementation(project(":ui:app"))
            implementation(project(":adapters:app-gateway"))
            implementation(project(":core:types"))
            implementation(project(":core:security"))
            implementation(project(":core:database"))
            implementation(project(":adapters:local-rpc"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.components.resources)
            implementation(libs.coroutines.core)
            implementation(libs.p2pkit.core)
            implementation(libs.p2pkit.lan)
            implementation(libs.p2pkit.rpc)
        }
        iosTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
}

evaluationDependsOn(":ui:app")
evaluationDependsOn(":core:database")
evaluationDependsOn(":core:security")
evaluationDependsOn(":adapters:app-gateway")
evaluationDependsOn(":adapters:local-rpc")

tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>("compileTestKotlinIosSimulatorArm64") {
    val friendKlibs = listOf(
        project.path,
        ":ui:app",
        ":core:database",
        ":core:security",
        ":adapters:app-gateway",
        ":adapters:local-rpc",
    ).map { path ->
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

providers.gradleProperty("ukkera.ios.simulator.udid").orNull?.takeIf { it.isNotBlank() }?.let { udid ->
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        device.set(udid)
        standalone.set(false)
    }
}
