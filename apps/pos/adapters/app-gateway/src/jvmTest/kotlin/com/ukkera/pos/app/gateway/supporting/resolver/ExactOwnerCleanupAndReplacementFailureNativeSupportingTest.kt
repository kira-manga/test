package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Self-authored native Room/SQLite + cold-restart qualification for #274 (E3-056):
 * qualifies exact-owner session cleanup, explicit replacement retirement, owner isolation
 * across concurrent sessions, and durable failure/revocation preservation across cold
 * process restart (`f.reopen()`) on genuine `MasterRoomDatabase`.
 */
class ExactOwnerCleanupAndReplacementFailureNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()

    private fun whRead(whId: DomainId): ReadRequest = ReadRequest(
        LocalConfigurationProfile.QUERY,
        LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, whId)),
    )

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    @Test
    fun exactOwnerLogoutReplacementAndColdReopenPreserveIsolationAndFailClosed(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ),
            extraSupervisorActions = setOf(SecurityAction.WAREHOUSE_CONFIGURE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.cleanup274")))

            val whA = id()
            val whB = id()
            committed(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ConfigureWarehouse(
                                null,
                                LocalWarehouseV1(whA, LocalNamesV1("Cleanup Warehouse A", "مخزن أ"), true),
                            ),
                        ),
                    ),
                ),
            )

            f.enrollSupervisor()
            val sup1 = f.supervisorCredentials(explicitDeviceMove = false)

            // Both owner and supervisor can perform authorized operations independently.
            assertIs<ReadReply.Data>(f.read(whRead(whA)))
            assertIs<ReadReply.Data>(f.readAs(sup1, whRead(whA)))

            // 1. Exact-owner logout cleans up ONLY sup1; owner remains live and unaffected.
            val logout1 = f.logoutAs(sup1)
            assertIs<LocalSignOutResult.Revoked>(logout1)

            val revokedRead = assertIs<ReadReply.Unavailable>(f.readAs(sup1, whRead(whA)))
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, revokedRead.reason)

            val revokedMutation = assertIs<MutationReply.Deferred>(
                f.executeAs(
                    sup1,
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ConfigureWarehouse(
                                null,
                                LocalWarehouseV1(id(), LocalNamesV1("Should Fail", "يفشل"), true),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, revokedMutation.reason)

            // Owner session was NOT disturbed by supervisor logout.
            committed(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ConfigureWarehouse(
                                null,
                                LocalWarehouseV1(whB, LocalNamesV1("Cleanup Warehouse B", "مخزن ب"), true),
                            ),
                        ),
                    ),
                ),
            )

            // 2. Replacement sign-in with explicitDeviceMove retires ONLY prior supervisor session.
            val sup2 = f.supervisorCredentials(explicitDeviceMove = false)
            assertIs<ReadReply.Data>(f.readAs(sup2, whRead(whB)))

            val sup3 = f.supervisorCredentials(explicitDeviceMove = true)
            assertIs<ReadReply.Data>(f.readAs(sup3, whRead(whB)))

            // Prior replaced supervisor session fails closed; owner session still succeeds.
            val replacedRead = assertIs<ReadReply.Unavailable>(f.readAs(sup2, whRead(whB)))
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, replacedRead.reason)
            assertIs<ReadReply.Data>(f.read(whRead(whB)))

            // 3. Cold restart (#274): full Room/SQLite reopen preserves committed state and retires pre-reopen tokens.
            f.reopen()

            assertIs<ReadReply.Unavailable>(f.readAs(sup3, whRead(whB)))
            val supAfterReopen = f.supervisorCredentials(explicitDeviceMove = false)
            assertIs<ReadReply.Data>(f.readAs(supAfterReopen, whRead(whA)))
            assertIs<ReadReply.Data>(f.read(whRead(whB)))
        } finally {
            f.close()
        }
    }
}
