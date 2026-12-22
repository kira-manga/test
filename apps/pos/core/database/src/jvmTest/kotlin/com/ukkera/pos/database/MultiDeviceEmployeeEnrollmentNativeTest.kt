package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Self-authored (NOT independent) multi-device employee enrollment test covering:
 * - Two admitted devices (Master + paired physical client target) in protected_device_admission
 *   with populated DEVICE_PAIRINGS and DEVICE_ADMISSIONS native ledgers,
 * - Full 15-grant Cashier preset (including NoMonetaryCeiling(EGP)),
 * - Real 36-second wall-clock delay between Company Head approval and employee password
 *   provisioning (> 30s single-call watchdog, < 5-minute PENDING_ACTION_MILLIS).
 */
class MultiDeviceEmployeeEnrollmentNativeTest {
    @Test
    fun secondEmployeeEnrollmentWithTwoAdmittedDevicesAndReal36SecondDelaySucceeds(): Unit = runBlocking {
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-multidevice-emp-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            for (role in listOf("master", "client")) LanProcessNativeSupport.privateDirectory(root.resolve(role))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            var target: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen(administrativeOwnerActions = setOf(SecurityAction.DEVICE_ADMINISTRATION))
                val original = master.service.originalLocalClient()

                // 1. Pair and admit a 2nd physical device (populates DEVICE_PAIRINGS + DEVICE_ADMISSIONS).
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    original.recoverRpcMasterOriginal(),
                ).value
                val active = DesktopClientTargetHandle(
                    DesktopDevicePairingTarget.prepareNew(
                        LanLinuxClientTargetPlatform(root.resolve("client")),
                        master.coordinates.scope,
                        setOf("POS_CLIENT"),
                    ),
                ).also { target = it }
                val sdk = active.acquireSdkIdentity(masterSdk.appId, "Synthetic paired client")
                val pairAction = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk),
                ).value
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(pairAction, active.respond(pairAction.challenge)),
                ).value
                val pairApproved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(pairApproved))
                active.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(pairApproved))

                val admitted = assertNotNull(original.currentAdmittedDeviceIds())
                assertEquals(
                    setOf(master.coordinates.deviceId, sdk.target.admission.deviceId),
                    admitted,
                    "Both Master and paired Client must be admitted before employee enrollment",
                )

                // 2. Prepare 2nd employee (cashier1) with all 15 Cashier grants across BOTH admitted devices.
                val requestId = DomainId.random()
                val actorId = DomainId.random()
                val scope = master.coordinates.scope
                val cashierActions = listOf(
                    SecurityAction.CATALOG_READ, SecurityAction.ORDER_CREATE, SecurityAction.ORDER_READ, SecurityAction.ORDER_EDIT,
                    SecurityAction.CASH_READ, SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.CASH_TRANSFER,
                    SecurityAction.CASH_RECEIVE, SecurityAction.CASH_CLOSE, SecurityAction.COLLECTION_BEGIN,
                    SecurityAction.COLLECTION_ATTEST, SecurityAction.COLLECTION_FINALIZE, SecurityAction.COLLECTION_FINALIZE_ZERO,
                    SecurityAction.OPERATION_RESULT_RECOVERY,
                )
                val grants = cashierActions.map { action ->
                    val limits = if (action.requiredLimits == RequiredLimits.NONE) PermissionLimits()
                    else PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                    PermissionGrant(
                        Permission(action, PermissionVerb.PERFORM),
                        scope,
                        GrantEffect.ALLOW,
                        limits,
                        OwnerAccess.OWN_ONLY,
                        namedSubjectId = actorId,
                    )
                }
                val definition = LocalAccountProvisioning(
                    actorId = actorId,
                    login = LocalLoginIdentifier("cashier1"),
                    policy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = actorId,
                        revision = Revision(0),
                        grants = grants,
                        sessionPolicy = LocalSessionPolicy(2),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = null,
                    ),
                    tokenPolicy = LocalTokenPolicy(60L * 60_000L, 8L * 3_600_000L),
                    admittedDeviceIds = admitted,
                )
                val empAction = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
                    original.prepareEmployeeEnrollment(requestId, definition, credentialWasProvided = true),
                    "prepareEmployeeEnrollment with 2 admitted devices must succeed",
                ).value

                // 3. Company Head approves cashier1.
                val approved = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                    original.approveEmployeeEnrollment(empAction, "head.one", "synthetic-head-pass-2026".toCharArray()),
                    "approveEmployeeEnrollment with 2 admitted devices must succeed",
                ).value

                // 4. Real 36-second wall-clock delay (> 30s single-call watchdog, < 5 min PENDING_ACTION_MILLIS).
                delay(36_000L)

                // 5. Provision cashier1 password via the exact approved original connection.
                val provResult = approved.provisionAccount(requestId, definition, "CashierPass123!".toCharArray())
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    provResult,
                    "provisionAccount after 36s real wall-clock delay with 2 admitted devices must return Applied; got $provResult",
                )
            } finally {
                runCatching { target?.close() }
                runCatching { master.close() }
                root.toFile().deleteRecursively()
            }
        }
    }
}
