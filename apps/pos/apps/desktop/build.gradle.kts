import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.tasks.Exec
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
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
// Build-time signing helper scripts under packaging/macos/ are excluded from the runtime JAR.
sourceSets.main {
    resources {
        srcDir("packaging/macos")
        exclude("*.sh")
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("ukkera.desktop.packaging.dir", layout.projectDirectory.dir("packaging").asFile.absolutePath)
}

compose.desktop {
    application {
        mainClass = "com.ukkera.pos.desktop.MainKt"
        // Optional explicit JDK home for the bundled jpackage runtime (e.g. JDK 17 on Windows so
        // NetworkInterface does not report unbound NDIS L2 LightWeight Filter pseudo-interfaces as
        // up under JDK 21's GetIfTable2, which P2pKit's strict OrganizationLan policy rejects as
        // CompetingActiveInterfaces). All POS modules and P2pKit 0.9.1 target JVM 17 bytecode.
        val runtimeProp = providers.gradleProperty("ukkera.desktop.runtimeJavaHome").orNull
        val runtimeJavaHome = (runtimeProp ?: providers.environmentVariable("UKKERA_DESKTOP_RUNTIME_JAVA_HOME").orNull)
            ?.trim()?.takeIf { it.isNotEmpty() }
        if (runtimeJavaHome != null) {
            val runtimeDir = File(runtimeJavaHome)
            val isWindows = providers.systemProperty("os.name").orNull.orEmpty().startsWith("Windows", ignoreCase = true)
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
        // Optional Windows MSIX package/service identity overrides for commercial builds
        // (DesktopWindowsPackageIdentity / DesktopWindowsServiceIdentity). Supplied only by
        // the packaging build; never defaulted.
        listOf("packageName", "publisher", "applicationId", "serviceName", "accountSid").forEach { name ->
            providers.gradleProperty("ukkera.windows.$name").orNull?.takeIf { it.isNotBlank() }?.let {
                jvmArgs += "-Dukkera.windows.$name=$it"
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
                signing {
                    val signingEnabled = providers.gradleProperty("compose.desktop.mac.sign").orNull
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: providers.gradleProperty("ukkera.mac.signing.enabled").orNull
                            ?.trim()?.takeIf { it.isNotEmpty() }
                    sign.set(signingEnabled.equals("true", ignoreCase = true))
                    val signingIdentity = providers.gradleProperty("compose.desktop.mac.signing.identity").orNull
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: providers.gradleProperty("ukkera.mac.signing.identity").orNull
                            ?.trim()?.takeIf { it.isNotEmpty() }
                    if (signingIdentity != null) {
                        identity.set(signingIdentity)
                    }
                    val signingKeychain = providers.gradleProperty("compose.desktop.mac.signing.keychain").orNull
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: providers.gradleProperty("ukkera.mac.signing.keychain").orNull
                            ?.trim()?.takeIf { it.isNotEmpty() }
                    if (signingKeychain != null) {
                        keychain.set(signingKeychain)
                    }
                    val signingPrefix = providers.gradleProperty("compose.desktop.mac.signing.prefix").orNull
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: providers.gradleProperty("ukkera.mac.signing.prefix").orNull
                            ?.trim()?.takeIf { it.isNotEmpty() }
                    if (signingPrefix != null) {
                        prefix.set(signingPrefix)
                    }
                }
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
            linux {
                debPackageVersion = "0.1.0"
                menuGroup = "Ukkera POS"
                appCategory = "Office"
            }
        }
    }
}

// Declare fonts-noto-core on Linux .deb packages so minimal desktop installations also have
// system Noto fallback fonts alongside the bundled Compose Noto Sans Arabic weights.
tasks.withType<AbstractJPackageTask>().configureEach {
    if (targetFormat == TargetFormat.Deb) {
        freeArgs.addAll("--linux-package-deps", "fonts-noto-core")
    }
}

tasks.register<Exec>("packageMsix") {
    group = "compose desktop"
    description = "Packages and signs the Windows MSIX bundle from the jpackage distributable."
    dependsOn("createDistributable")

    val appImageDir = layout.buildDirectory.dir("compose/binaries/main/app/UkkeraPOS")
    val defaultOutputDir = layout.buildDirectory.dir("compose/binaries/main/msix")
    val defaultManifest = layout.projectDirectory.file("packaging/windows/AppxManifest.xml.template")
    val defaultCertificate = layout.projectDirectory.file("packaging/windows/UkkeraPOS-Test-Signing.cer")
    val msixScript = rootProject.projectDir.parentFile.parentFile.resolve("scripts/pos/desktop/package-msix.ps1")

    val versionProp = providers.gradleProperty("ukkera.windows.msixVersion").orElse("0.1.0.0")
    val manifestProp = providers.gradleProperty("ukkera.windows.msixManifestTemplate")
        .orElse(defaultManifest.asFile.absolutePath)
    val certProp = providers.gradleProperty("ukkera.windows.msixCertificate")
        .orElse(defaultCertificate.asFile.absolutePath)
    val outputDirProp = providers.gradleProperty("ukkera.windows.msixOutputDir")
        .orElse(defaultOutputDir.map { it.asFile.absolutePath })
    val expectedFamilyNameProp = providers.gradleProperty("ukkera.windows.expectedFamilyName")
    val osNameProp = providers.systemProperty("os.name").orElse("")

    doFirst {
        val osName = osNameProp.get()
        if (!osName.startsWith("Windows", ignoreCase = true)) {
            throw GradleException(
                "Task :apps:desktop:packageMsix requires Windows with the Windows SDK (makeappx.exe and signtool.exe); " +
                    "current OS is '${osName.ifBlank { "unknown" }}'.",
            )
        }
        val version = versionProp.get().trim()
        if (!Regex("""^\d+\.\d+\.\d+\.0$""").matches(version)) {
            throw GradleException(
                "ukkera.windows.msixVersion must be four-part with a zero revision (e.g. 0.1.0.0): '$version'",
            )
        }
        if (!msixScript.isFile) {
            throw GradleException("Windows MSIX packaging script not found: ${msixScript.absolutePath}")
        }
        val appImageFile = appImageDir.get().asFile
        if (!appImageFile.resolve("UkkeraPOS.exe").isFile) {
            throw GradleException("Packaged UkkeraPOS.exe not found in app image: ${appImageFile.absolutePath}")
        }
        val manifestFile = File(manifestProp.get().trim())
        if (!manifestFile.isFile) {
            throw GradleException("Windows MSIX manifest template not found: ${manifestFile.absolutePath}")
        }
        val certFile = File(certProp.get().trim())
        if (!certFile.isFile) {
            throw GradleException("Windows MSIX certificate not found: ${certFile.absolutePath}")
        }
        val outputDirFile = File(outputDirProp.get().trim())
        val cmd = mutableListOf(
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            msixScript.absolutePath,
            "-AppImage",
            appImageFile.absolutePath,
            "-Version",
            version,
            "-ManifestTemplate",
            manifestFile.absolutePath,
            "-Certificate",
            certFile.absolutePath,
            "-OutputDir",
            outputDirFile.absolutePath,
        )
        expectedFamilyNameProp.orNull?.trim()?.takeIf { it.isNotEmpty() }?.let { familyName ->
            cmd += listOf("-ExpectedFamilyName", familyName)
        }
        commandLine(cmd)
    }
}
