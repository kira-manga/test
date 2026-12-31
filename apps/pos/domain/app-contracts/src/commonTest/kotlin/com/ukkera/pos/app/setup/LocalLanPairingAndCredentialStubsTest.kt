package com.ukkera.pos.app.setup

import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UnavailableLocalEnrollment
import com.ukkera.pos.app.UnavailableLocalWorkflows
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LocalLanPairingAndCredentialStubsTest {
    private val scope = BranchScope(
        organizationId = DomainId("00000000-0000-4000-8000-000000000001"),
        companyId = DomainId("00000000-0000-4000-8000-000000000002"),
        branchId = DomainId("00000000-0000-4000-8000-000000000003"),
    )
    private val token = "0123456789abcdef0123456789abcdef"

    @Test
    fun beaconRejectsUnknownBusinessTypeAndBlankFieldsAfterPipeSanitization() {
        val valid = LocalLanPairingBeaconV1(
            branchName = "Main Branch",
            companyName = "Ukkera Co",
            businessType = LocalBusinessType.CAFE,
            scope = scope,
            hostAddress = "192.168.1.25",
            pairingPort = 47472,
            sessionTag = token,
            masterFingerprintShort = "ABCD1234",
            masterRpcPort = 47473,
        )
        assertNotNull(LocalLanPairingBeaconV1.decodeWire(valid.encodeWire()))

        val unknownTypeWire = valid.encodeWire().decodeToString().replace("|CAFE|", "|UNKNOWN_FUTURE_TYPE|").encodeToByteArray()
        assertNull(
            LocalLanPairingBeaconV1.decodeWire(unknownTypeWire),
            "Unknown businessType must fail closed instead of defaulting to RETAIL",
        )

        val pipeOnlyBranch = valid.copy(branchName = "|||")
        assertFailsWith<IllegalArgumentException> { pipeOnlyBranch.encodeWire() }

        val pipeOnlyCompany = valid.copy(companyName = " | \n ")
        assertFailsWith<IllegalArgumentException> { pipeOnlyCompany.encodeWire() }
    }

    @Test
    fun pairingInviteRejectsInvalidUtf8AndNonZeroBase64UrlPaddingBits() {
        val invite = LocalLanPairingInviteV1(
            scope = scope,
            hostAddress = "192.168.1.10",
            hostPort = 47472,
            pairingToken = token,
        )
        assertNotNull(LocalLanPairingInviteV1.parse(invite.toCopyableCode()))

        // 1 byte (0x61 = 'a') encodes as "YQ" (c1 = 0x10 -> low 4 bits == 0).
        // Flipping low 4 bits to "YR" (c1 = 0x11) must be rejected!
        assertNotNull(LocalLanPairingInviteV1.decodeBase64Url("YQ"))
        assertNull(LocalLanPairingInviteV1.decodeBase64Url("YR"))

        // 2 bytes (0x61, 0x62 = "ab") encodes as "YWI" (c2 = 0x08 -> low 2 bits == 0).
        // Flipping low 2 bits to "YWJ" (c2 = 0x09) must be rejected!
        assertNotNull(LocalLanPairingInviteV1.decodeBase64Url("YWI"))
        assertNull(LocalLanPairingInviteV1.decodeBase64Url("YWJ"))

        // Valid base64url wrapping invalid UTF-8 bytes must fail closed in parse().
        val badUtf8B64 = LocalLanPairingInviteV1.encodeBase64Url(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x7C))
        assertNull(LocalLanPairingInviteV1.parse("UKK1-$badUtf8B64"))
    }

    @Test
    fun unavailableCredentialStubsZeroFillCharArraySecretsBeforeReturning() = runTest {
        val deps = AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP))

        val enrollPw = "SecretEnroll!1".toCharArray()
        UnavailableLocalEnrollment.enroll(scope.branchId, "cashier", "Cashier", enrollPw)
        assertContentEquals(CharArray(enrollPw.size) { '\u0000' }, enrollPw)

        val branchSecret = "BranchPass!2".toCharArray()
        deps.branchGateway.signIn("cashier", branchSecret)
        assertContentEquals(CharArray(branchSecret.size) { '\u0000' }, branchSecret)

        val centralSecret = "CentralPass!3".toCharArray()
        deps.centralGateway.signIn("admin", centralSecret)
        assertContentEquals(CharArray(centralSecret.size) { '\u0000' }, centralSecret)

        val approverPw = "ManagerPass!4".toCharArray()
        UnavailableLocalWorkflows.issueActionApproval(
            operationId = OperationId("00000000-0000-4000-8000-000000000099"),
            confirmationDigest = PayloadDigest("a".repeat(64)),
            approverLogin = "manager",
            approverPassword = approverPw,
        )
        assertContentEquals(CharArray(approverPw.size) { '\u0000' }, approverPw)
    }
}
