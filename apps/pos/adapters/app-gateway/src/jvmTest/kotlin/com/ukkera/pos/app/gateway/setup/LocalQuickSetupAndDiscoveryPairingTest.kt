package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.computePairingMatchCodeV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for Milestone 1 Rework:
 * 1. Zero-QR LAN discovery beacon wire codec + live UDP discovery round-trip + TCP GET_INFO manual fallback
 * 2. Bluetooth-style 6-digit SAS match code determinism & MITM resistance
 * 3. File-backed Master head custody & CSPRNG internal secret generation
 * 4. Super-User single-owner account provisioning & role preset factories
 */
class LocalQuickSetupAndDiscoveryPairingTest {

    private fun testScope(): BranchScope = BranchScope(
        DomainId.random(),
        DomainId.random(),
        DomainId.random(),
    )

    @Test
    fun lanDiscoveryBeaconWireCodecRoundTripsAndSanitizesFields() {
        val scope = testScope()
        val tag = DomainId.random().value.replace("-", "").lowercase()
        val beacon = LocalLanPairingBeaconV1(
            branchName = "Downtown Cafe",
            companyName = "Ukkera Roasters",
            businessType = LocalBusinessType.CAFE,
            scope = scope,
            hostAddress = "192.168.1.42",
            pairingPort = 44556,
            sessionTag = tag,
            masterFingerprintShort = "a1b2c3d4e5f6",
        )
        val encoded = beacon.encodeWire()
        val decoded = LocalLanPairingBeaconV1.decodeWire(encoded)
        assertNotNull(decoded)
        assertEquals(beacon, decoded)
        assertEquals("192.168.1.42", decoded.toCourierInvite().hostAddress)
        assertEquals(44556, decoded.toCourierInvite().hostPort)
        assertNull(LocalLanPairingBeaconV1.decodeWire("INVALID|DATA".encodeToByteArray()))
    }

    @Test
    fun bluetoothStyleSixDigitMatchCodeIsDeterministicAndDetectsMitmSubstitution() {
        val scope = testScope()
        val tag = DomainId.random().value.replace("-", "").lowercase()
        val deviceA = DomainId.random()
        val deviceB = DomainId.random()
        val challenge1 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val challenge2 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"

        val codeClient = computePairingMatchCodeV1(scope, tag, deviceA, challenge1)
        val codeMaster = computePairingMatchCodeV1(scope, tag, deviceA, challenge1)
        assertEquals(codeClient, codeMaster)
        assertTrue(Regex("\\d{3} \\d{3}").matches(codeClient), "Expected XXX XXX format, got $codeClient")

        val codeMitmDevice = computePairingMatchCodeV1(scope, tag, deviceB, challenge1)
        val codeMitmChallenge = computePairingMatchCodeV1(scope, tag, deviceA, challenge2)
        assertNotEquals(codeClient, codeMitmDevice)
        assertNotEquals(codeClient, codeMitmChallenge)
    }

    @Test
    fun manualTcpFallbackGetInfoReturnsMasterBeaconWithoutQrToken() = runBlocking {
        val scope = testScope()
        val tag = DomainId.random().value.replace("-", "").lowercase()
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val state = LanPairingCourierState(tag) {}
        val handle = startLanPairingServer("127.0.0.1", state, serverScope)
        try {
            val beacon = LocalLanPairingBeaconV1(
                branchName = "Main Retail",
                companyName = "Main Retail",
                businessType = LocalBusinessType.RETAIL,
                scope = scope,
                hostAddress = handle.boundAddress,
                pairingPort = handle.boundPort,
                sessionTag = tag,
            )
            state.setPublicBeacon(beacon)

            val probe = probeLanPairingEndpointInfo("127.0.0.1", handle.boundPort)
            assertTrue(probe is LanPairingClientResult.Ok, "Expected Ok, got $probe")
            val decoded = LocalLanPairingBeaconV1.decodeWire(probe.bytes)
            assertEquals(beacon, decoded)
        } finally {
            handle.close()
            state.clearSecrets()
            serverScope.cancel()
        }
    }

    @Test
    fun udpLanDiscoveryBroadcasterAndScannerFindMasterAutomatically() = runBlocking {
        val scope = testScope()
        val tag = DomainId.random().value.replace("-", "").lowercase()
        val beacon = LocalLanPairingBeaconV1(
            branchName = "AutoDiscover Bistro",
            companyName = "AutoDiscover Bistro",
            businessType = LocalBusinessType.RESTAURANT,
            scope = scope,
            hostAddress = "127.0.0.1",
            pairingPort = 45678,
            sessionTag = tag,
        )
        val netScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val found = CompletableDeferred<LocalLanPairingBeaconV1>()
        val broadcaster = startLanDiscoveryBroadcaster(beacon, netScope)
        val scanner = startLanDiscoveryScanner(netScope) { discovered ->
            if (discovered.sessionTag == tag) found.complete(discovered)
        }
        try {
            val discovered = withTimeout(6_000L) { found.await() }
            assertEquals("AutoDiscover Bistro", discovered.branchName)
            assertEquals(LocalBusinessType.RESTAURANT, discovered.businessType)
            assertEquals(45678, discovered.pairingPort)
        } finally {
            scanner.close()
            broadcaster.close()
            netScope.cancel()
        }
    }

    @Test
    fun fileMasterHeadCustodyPersistsProfileAndWipesSecretsCleanly() {
        val dir = Files.createTempDirectory("ukkera-head-custody-test").toFile()
        try {
            val file = File(dir, "head-custody.dat")
            val custody = FileLocalMasterHeadCustody(file)
            assertFalse(custody.hasHeadCustody())
            val secret = generateRandomInternalSecret(32)
            assertTrue(secret.size == 32)
            val profile = LocalMasterQuickBranchProfile(
                branchName = "Cairo Flagship",
                businessType = LocalBusinessType.CLOTHING,
                currencyCode = "EGP",
                taxRatePercent = "14",
                ownerLogin = "owner1",
                ownerDisplayName = "Ahmed Manager",
            )
            custody.saveHeadCustody("head.abc12345", secret, profile)
            assertTrue(custody.hasHeadCustody())
            assertEquals("head.abc12345", custody.readHeadLogin())
            val readBack = custody.readHeadSecretCopy()
            assertNotNull(readBack)
            assertEquals(String(secret), String(readBack))
            readBack.fill('\u0000')
            secret.fill('\u0000')
            assertEquals(profile, custody.readBranchProfile())

            custody.clear()
            assertFalse(custody.hasHeadCustody())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun superUserAccountProvisioningIncludesAllBranchManagementAndSalesPermissions() {
        val scope = testScope()
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val account = buildSuperUserAccountProvisioning(
            scope = scope,
            actorId = actorId,
            admittedDeviceIds = setOf(deviceId),
            ownerLogin = "manager1",
        )
        val grantedActions = account.policy.grants.map { it.permission.action }.toSet()
        assertTrue(SecurityAction.ORDER_CREATE in grantedActions)
        assertTrue(SecurityAction.CASH_OPEN in grantedActions)
        assertTrue(SecurityAction.CATALOG_ACTIVATE in grantedActions)
        assertTrue(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION in grantedActions)
        assertTrue(SecurityAction.DEVICE_ADMINISTRATION in grantedActions)
        assertTrue(SecurityAction.MASTER_LIFECYCLE in grantedActions)
        assertEquals("manager1", account.login.value)

        val quickInput = LocalSetupQuickBranchInput(
            branchName = "Supermarket One",
            businessType = LocalBusinessType.SUPERMARKET,
            currencyCode = "EGP",
            taxRatePercent = "14",
            ownerDisplayName = "Mona Owner",
            ownerLogin = "mona",
        )
        assertEquals(LocalBusinessType.SUPERMARKET, quickInput.businessType)
    }
}
