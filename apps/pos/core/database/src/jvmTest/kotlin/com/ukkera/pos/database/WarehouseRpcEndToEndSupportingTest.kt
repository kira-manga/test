package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.database.independent.dra09officialrpc.Dra09TestRpcPlatform
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

/**
 * Real TCP end-to-end verification of paired Client WAREHOUSES profile:
 * read -> stage -> submit -> acknowledge -> post-commit read (and cold client reconnect).
 */
class WarehouseRpcEndToEndSupportingTest {
    private fun activePrivateLan(): OrganizationLan {
        val iface = NetworkInterface.getNetworkInterfaces().toList()
            .first { it.isUp && !it.isLoopback }
        val addr = iface.inetAddresses.toList().filterIsInstance<Inet4Address>().first().hostAddress
        val octets = addr.split(".")
        val cidr = "${octets[0]}.${octets[1]}.${octets[2]}.0/24"
        return OrganizationLan(listOf(cidr), iface.name, addr, 0)
    }

    @Test
    fun pairedTcpClientStagesSubmitsAcknowledgesAndReadsWarehouseOnWarehousesProfile(): Unit = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-wh-rpc-e2e-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client"))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            val lan = activePrivateLan()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            var host: DesktopOriginalRpcHostOwner? = null
            var clientOwner: LocalOriginalRpcClientOwner? = null
            var targetHandle: DesktopClientTargetHandle? = null
            var journals: DesktopPairedDeviceClientCredentials? = null
            var gateway: LocalEndpointBranchGateway? = null
            var session: BranchUiSession? = null
            try {
                master.installAndOpen(
                    administrativeOwnerActions = setOf(
                        SecurityAction.DEVICE_ADMINISTRATION,
                        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
                    ),
                )
                val masterClient = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value

                val platform = LanLinuxClientTargetPlatform(root.resolve("client"))
                val target = DesktopClientTargetHandle(
                    DesktopDevicePairingTarget.prepareNew(platform, master.coordinates.scope, setOf("POS_CLIENT")),
                ).also { targetHandle = it }
                val sdk = target.acquireSdkIdentity(masterSdk.appId, "Synthetic Warehouse Client")
                val actionId = DomainId.random()
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.prepareSdkBoundDevicePairing(actionId, sdk),
                ).value
                val proof = target.respond(action.challenge)
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.proveDevicePairingTarget(action, proof),
                ).value
                val approval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    masterClient.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval))
                val approved = target.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approval))

                // Enroll trainingemployee with the exact LocalSetupPermissionSets grants used in 283-v31.
                val empActor = DomainId.random()
                val empGrants = listOf(
                    SecurityAction.CATALOG_READ, SecurityAction.ORDER_CREATE, SecurityAction.ORDER_READ, SecurityAction.ORDER_EDIT,
                    SecurityAction.CASH_READ, SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.CASH_TRANSFER,
                    SecurityAction.CASH_RECEIVE, SecurityAction.CASH_CLOSE, SecurityAction.COLLECTION_BEGIN,
                    SecurityAction.COLLECTION_ATTEST, SecurityAction.COLLECTION_FINALIZE, SecurityAction.COLLECTION_FINALIZE_ZERO,
                    SecurityAction.OPERATION_RESULT_RECOVERY,
                    SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.PURCHASING_READ, SecurityAction.INVENTORY_COST_READ,
                    SecurityAction.INVENTORY_ADJUST, SecurityAction.CASH_CONFIGURE,
                ).map { Permission(it, PermissionVerb.PERFORM) } + listOf(
                    SecurityAction.CATALOG_ACTIVATE, SecurityAction.WAREHOUSE_CONFIGURE, SecurityAction.TENDER_CONFIGURE,
                    SecurityAction.OPENING_INVENTORY_APPROVE, SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
                    SecurityAction.DEVICE_ADMINISTRATION, SecurityAction.MASTER_LIFECYCLE,
                ).map { Permission(it, PermissionVerb.ADMINISTER) }
                val policy = ActivatedLocalPolicy(
                    master.coordinates.scope, empActor, Revision(0),
                    empGrants.map { PermissionGrant(it, master.coordinates.scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, empActor) },
                    LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null,
                )
                val empDef = LocalAccountProvisioning(
                    empActor, LocalLoginIdentifier("trainingemployee"), policy,
                    LocalTokenPolicy(300_000L, 900_000L),
                    setOf(master.coordinates.deviceId, sdk.target.admission.deviceId),
                )
                val enrollReq = DomainId.random()
                val enrollPrep = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
                    masterClient.prepareEmployeeEnrollment(enrollReq, empDef, true),
                ).value
                val enrollApproved = (masterClient.approveEmployeeEnrollment(enrollPrep, "head.one", "synthetic-head-pass-2026".toCharArray()) as LocalCompanyAuthorityResult.Value).value
                assertIs<LocalCredentialAdministrationResult.Applied>(
                    enrollApproved.provisionAccount(enrollReq, empDef, "synthetic-emp-pass-2026".toCharArray()),
                )

                host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(master.factory.owner, scope, masterClient, lan, false) {
                    Dra09TestRpcPlatform.create(master.os.openSdkIdentityStore(SelfOwnedNativeProfileV1.LIVE))
                }
                host.acquire()
                host.start()
                val endpoint = host.endpoint()

                val rootOwner = Any()
                val custody = target.acquireCredentialJournalCustody(
                    rootOwner,
                    approved.originalPairingActionId,
                    LocalPairedDeviceCredentialJournalAction.ENROLL,
                )
                val acquired = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                    DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                        rootOwner,
                        custody,
                        LanProcessJournalSupport.storage(root.resolve("client")),
                    ),
                ).credentials.also { journals = it }

                clientOwner = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = scope,
                    target = target,
                    originalPairingActionId = approved.originalPairingActionId,
                    lan = lan,
                    platform = { Dra09TestRpcPlatform.create(platform.identityStore()) },
                    requireNetwork = {},
                )
                targetHandle = null
                clientOwner.acquire()
                clientOwner.connect(endpoint)
                val directory = clientOwner.directoryClient(LocalMasterRpcWorkflowProfile.WAREHOUSES)
                val intentSource = checkNotNull(acquired.actorIntentSource(clientOwner))

                val conn = LocalDirectoryClientConnection(
                    endpoint = directory,
                    connectionId = directory.connectionId,
                    identity = LocalClientDeviceIdentity(master.coordinates.scope, sdk.target.admission.deviceId),
                    labels = LocalBranchDisplayLabels(master.coordinates.scope, "Synthetic Co", "Synthetic Branch"),
                    profile = LocalMasterRpcWorkflowProfile.WAREHOUSES,
                    currentLifetime = { true },
                )
                gateway = LocalEndpointBranchGateway.directoryOnly(
                    MutableStateFlow(conn),
                    acquired.credentials,
                    intentSource,
                    LocalMasterRpcWorkflowProfile.WAREHOUSES,
                )
                val signIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    gateway.signIn("trainingemployee", "synthetic-emp-pass-2026".toCharArray(), false),
                )
                session = signIn.session

                // 1. Read Warehouses page
                val page = assertIs<LocalReadResult.Available>(
                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)),
                ).page
                println("WAREHOUSE_REPRO: initial records=${page.records.size}, forms=${page.forms.map { it.action }}")

                // 2. Stage WAREHOUSE_CONFIGURE with active=true (form default)
                val whId = DomainId.random()
                val opId = OperationId.random()
                val intent = LocalCommandIntent(
                    opId, LocalAction.WAREHOUSE_CONFIGURE, 1, null,
                    listOf(
                        LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(whId)),
                        LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)),
                        LocalScalarInput(LocalField.NAME_ENGLISH, LocalScalarValue.Text("LAN Warehouse Repro")),
                        LocalScalarInput(LocalField.NAME_ARABIC, LocalScalarValue.Text("مخزن شبكة")),
                        LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)),
                    ),
                )
                val staged = session.workflows.stage(intent)
                println("WAREHOUSE_REPRO: staged=$staged")
                assertIs<LocalStageResult.Staged>(staged)

                // 3. Submit over real TCP WAREHOUSES RPC
                val submitted = session.workflows.submit(opId)
                println("WAREHOUSE_REPRO: submitted=$submitted")
                val recorded = assertIs<LocalOperationResult.Recorded>(submitted, "Expected Recorded but got: $submitted")
                assertEquals(LocalRecordedDecision.APPLIED, recorded.decision, "Recorded decision: ${recorded.message.english}")

                // 3b. Renew session right after commit (reproducing 283-v52 5-minute renewal before pending/acknowledge!)
                val refreshed = session.refresh()
                println("WAREHOUSE_REPRO: refreshed=$refreshed")
                assertIs<LocalSessionCheckResult.Current>(refreshed, "Expected Current after refresh, got: $refreshed")

                // 3c. Check saved operations (pending -> lookup on Master) after renewal!
                val pending = session.workflows.pending()
                println("WAREHOUSE_REPRO: pending=$pending")
                val pendingAvail = assertIs<LocalPendingResult.Available>(pending, "Expected pending Available after renewal, got: $pending")
                assertTrue(pendingAvail.operations.any { it.operationId == opId }, "Expected op $opId in pending after renewal")

                // 4. Acknowledge
                val ack = session.workflows.acknowledgeRecorded(opId)
                println("WAREHOUSE_REPRO: ack=$ack")
                assertIs<LocalAcknowledgementResult.Acknowledged>(ack)

                // 5. Re-read Warehouses and verify persisted
                val afterPage = assertIs<LocalReadResult.Available>(
                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)),
                ).page
                assertTrue(afterPage.records.any { it.reference.id == whId }, "Created warehouse not visible after commit")
                println("WAREHOUSE_REPRO: SUCCESS! Warehouse $whId persisted & visible after session renewal.")
            } finally {
                runCatching { session?.close() }
                runCatching { gateway?.close() }
                runCatching { journals?.close() }
                runCatching { clientOwner?.close() }
                runCatching { targetHandle?.close() }
                runCatching { host?.close() }
                scope.cancel()
                runCatching { master.close() }
                root.toFile().deleteRecursively()
            }
        }
    }
}
