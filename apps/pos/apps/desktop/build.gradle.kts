import java.io.File
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<JavaCompile>().configureEach { options.release.set(17) }

dependencies {
    implementation(project(":ui:app"))
    implementation(project(":adapters:app-gateway"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    runtimeOnly(libs.slf4j.nop)
    testImplementation(kotlin("test-junit"))
}

// The macOS LaunchAgent template is bundled so the running app can render it (DesktopMacServiceAgent).
sourceSets.main { resources.srcDir("packaging/macos") }

tasks.withType<Test>().configureEach {
    systemProperty("ukkera.desktop.packaging.dir", layout.projectDirectory.dir("packaging").asFile.absolutePath)
}

compose.desktop {
    application {
        mainClass = "com.ukkera.pos.desktop.MainKt"
        // Optional explicit JDK home for the bundled jpackage runtime (e.g. JDK 17 on Windows so
        // NetworkInterface does not report unbound NDIS L2 LightWeight Filter pseudo-interfaces as
        // up under JDK 21's GetIfTable2, which P2pKit's strict OrganizationLan policy rejects as
        // CompetingActiveInterfaces). All POS modules and P2pKit 0.8.0-rc13 target JVM 17 bytecode.
        val runtimeProp = providers.gradleProperty("ukkera.desktop.runtimeJavaHome").orNull
        val runtimeJavaHome = (runtimeProp ?: providers.environmentVariable("UKKERA_DESKTOP_RUNTIME_JAVA_HOME").orNull)
            ?.trim()?.takeIf { it.isNotEmpty() }
        if (runtimeJavaHome != null) {
            val runtimeDir = File(runtimeJavaHome)
            val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
            val jpackageRelPath = if (isWindows) "bin/jpackage.exe" else "bin/jpackage"
            require(
                runtimeDir.isAbsolute &&
                    runtimeDir.isDirectory &&
                    runtimeDir.resolve("release").isFile &&
                    runtimeDir.resolve(jpackageRelPath).isFile
            ) {
                "Configured desktop runtime JDK home must be an absolute JDK directory containing release and " +
                    "$jpackageRelPath: ${runtimeDir.path}"
            }
            javaHome = runtimeDir.absolutePath
        }
        // Bound heap & direct memory and periodically uncommit idle G1 regions back to the OS
        // so long-running Windows/macOS/Linux Master services stay lean instead of growing to
        // OpenJDK's default 25%-of-RAM heap ceiling (observed 2.29 GB on Windows Master).
        jvmArgs += listOf(
            "-Xms64m",
            "-Xmx512m",
            "-XX:MaxMetaspaceSize=256m",
            "-XX:MaxDirectMemorySize=128m",
            "-XX:+UseG1GC",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxHeapFreeRatio=30",
            "-XX:G1PeriodicGCInterval=60000",
            "-XX:+G1PeriodicGCInvokesConcurrent",
        )
        // Expected macOS Master service identity from the owner's signing certificate
        // (DesktopMacServiceIdentity). Supplied only by the signing build; never defaulted.
        listOf("teamIdentifier", "designatedRequirementSha256").forEach { name ->
            providers.gradleProperty("ukkera.mac.signing.$name").orNull?.takeIf { it.isNotBlank() }?.let {
                jvmArgs += "-Dukkera.mac.signing.$name=$it"
            }
        }
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            // Required by DesktopSetupUnixIpc (jdk.net.ExtendedSocketOptions.SO_PEERCRED) on macOS/Linux,
            // Windows Java Access Bridge (jdk.accessibility), and Linux GNOME java-atk-wrapper
            // (org.GNOME.Accessibility.AtkWrapper -> java.lang.management.ManagementFactory).
            modules("jdk.net", "jdk.crypto.ec", "java.logging", "jdk.accessibility", "java.management")
            packageName = "UkkeraPOS"
            packageVersion = "0.1.0"
            description = "Ukkera POS local qualification shell — not a live checkout"
            vendor = "Ukkera"
            copyright = "(c) 2026 Ukkera"
            macOS {
                bundleID = "com.ukkera.pos.local.desktop"
                // jpackage requires a positive leading macOS application version.
                packageVersion = "1.0.0"
                dmgPackageVersion = "1.0.0"
            }
            windows {
                // Stable identity so a later MSI can replace this local test install
                // instead of appearing as an unrelated product.
                upgradeUuid = "8B0F4A62-3C7D-4E19-9A5B-6D2F1C8E7A30"
                msiPackageVersion = "0.1.0"
                perUserInstall = true
                shortcut = true
                menu = true
                menuGroup = "Ukkera POS"
            }
        }
    }
}
