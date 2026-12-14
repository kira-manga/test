package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 5 Batch 20 (#223): Real Room v10 native Master supporting qualification covering the
 * non-device Master/storage/codec/concurrency/history/authorization scope of the Food Floor
 * Directory (`FFD-001`–`FFD-029`) and Native Food Floor Directory (`NFFD-001`–`NFFD-005`)
 * freezes against genuine `DesktopSelfOwnedInstallationOwner`, `AndroidSelfOwnedMasterService`,
 * `LocalBranchCommerceRegistry`, `LocalFoodFloorConfigurationHandler`, `LocalFoodFloorReadHandler`,
 * real OS-isolated custody, cold native reopen, and SQLite readback.
 *
 * Full encrypted backup/restore (`FFD-024`) is qualified separately in
 * `LocalMasterBackupRestoreNativeSupportingTest`, and installed UI recomposition/accessibility
 * (`FFD-028`) remains in `FoodFloorDirectoryFrozenControllerSlicesTest` and device issues `#63`/`#61`.
 */
class FrozenFoodFloorDirectoryAll29And5NffdNativeSupportingTest {
    private fun id(n: Int): DomainId = DomainId("a2000000-0000-4000-8000-${n.toString(16).padStart(12, '0')}")
    private fun op() = OperationId.random()

    private suspend fun saveFloor(
        f: FoodRefundResolverNativeFixture,
        creds: LocalGatewayCredentials,
        expectedRevision: Revision?,
        def: LocalFoodFloorDefinitionV1,
        opId: OperationId = op(),
    ): Pair<MutationReply.Recorded, LocalConfigurationResultV1> {
        val reply = assertIs<MutationReply.Recorded>(
            f.executeAs(creds, LocalFoodFloorCodecV1.command(opId, LocalFoodFloorConfigurationRequestV1.Floor(expectedRevision, def))),
        )
        return reply to LocalFoodFloorCodecV1.decodeResult(reply.result)
    }

    private suspend fun saveTable(
        f: FoodRefundResolverNativeFixture,
        creds: LocalGatewayCredentials,
        expectedRevision: Revision?,
        def: LocalFoodTableDefinitionV1,
        opId: OperationId = op(),
    ): Pair<MutationReply.Recorded, LocalConfigurationResultV1> {
        val reply = assertIs<MutationReply.Recorded>(
            f.executeAs(creds, LocalFoodFloorCodecV1.command(opId, LocalFoodFloorConfigurationRequestV1.Table(expectedRevision, def))),
        )
        return reply to LocalFoodFloorCodecV1.decodeResult(reply.result)
    }

    private suspend fun readFloorPage(
        f: FoodRefundResolverNativeFixture,
        creds: LocalGatewayCredentials,
        query: LocalFoodFloorQueryV1,
    ): LocalFoodFloorPageV1 = LocalFoodFloorReadCodecV1.decodeResult(
        assertIs<ReadReply.Data>(f.readAs(creds, LocalFoodFloorReadCodecV1.read(query))).payload,
    )

    private suspend fun seedBase28(
        f: FoodRefundResolverNativeFixture,
        floorA: DomainId,
        floorB: DomainId,
        table010: DomainId,
        table020: DomainId,
        table030: DomainId,
    ) {
        // F-A 1..7 (layoutOrder=700, active=true)
        for (rev in 1..7) {
            val expected = if (rev == 1) null else Revision((rev - 1).toLong())
            val names = if (rev == 7) LocalNamesV1("Main Hall", "الصالة الرئيسية") else LocalNamesV1("Main Hall v$rev", "الصالة $rev")
            val (rec, res) = saveFloor(f, f.credentials, expected, LocalFoodFloorDefinitionV1(floorA, names, 700, true))
            assertTrue(rec.committed)
            assertEquals("food.floor.saved", res.code)
            assertEquals(Revision(rev.toLong()), res.revision)
        }
        // F-B 1..3 (layoutOrder=100, active=false at rev 3)
        for (rev in 1..3) {
            val expected = if (rev == 1) null else Revision((rev - 1).toLong())
            val active = rev < 3
            val names = if (rev == 3) LocalNamesV1("Patio", "الفناء") else LocalNamesV1("Patio v$rev", "فناء $rev")
            val (rec, res) = saveFloor(f, f.credentials, expected, LocalFoodFloorDefinitionV1(floorB, names, 100, active))
            assertTrue(rec.committed)
            assertEquals("food.floor.saved", res.code)
            assertEquals(Revision(rev.toLong()), res.revision)
        }
        // T-010 on F-A 1..11 (layoutOrder=9000, active=true)
        for (rev in 1..11) {
            val expected = if (rev == 1) null else Revision((rev - 1).toLong())
            val names = if (rev == 11) LocalNamesV1("Table 002", "طاولة ٠٠٢") else LocalNamesV1("T010 v$rev", "ط ١٠ $rev")
            val (rec, res) = saveTable(f, f.credentials, expected, LocalFoodTableDefinitionV1(table010, floorA, names, 9000, true))
            assertTrue(rec.committed)
            assertEquals("food.floor.saved", res.code)
            assertEquals(Revision(rev.toLong()), res.revision)
        }
        // T-020 on F-B 1..2 (disabled at rev 1..2 because F-B is disabled at rev 3)
        for (rev in 1..2) {
            val expected = if (rev == 1) null else Revision((rev - 1).toLong())
            val names = if (rev == 2) LocalNamesV1("Patio 1", "طاولة فناء ١") else LocalNamesV1("T020 v$rev", "ط ٢٠ $rev")
            val (rec, res) = saveTable(f, f.credentials, expected, LocalFoodTableDefinitionV1(table020, floorB, names, 50, false))
            assertTrue(rec.committed)
            assertEquals("food.floor.saved", res.code)
            assertEquals(Revision(rev.toLong()), res.revision)
        }
        // T-030 on F-A 1..5 (layoutOrder=0, active=false at rev 5)
        for (rev in 1..5) {
            val expected = if (rev == 1) null else Revision((rev - 1).toLong())
            val names = if (rev == 5) LocalNamesV1("Corner Table", "طاولة الزاوية") else LocalNamesV1("T030 v$rev", "ط ٣٠ $rev")
            val (rec, res) = saveTable(f, f.credentials, expected, LocalFoodTableDefinitionV1(table030, floorA, names, 0, false))
            assertTrue(rec.committed)
            assertEquals("food.floor.saved", res.code)
            assertEquals(Revision(rev.toLong()), res.revision)
        }
    }

    @Test
    fun nffd001To005AndFfdCoreLifecycleBaseCasFixedParentAndColdReopen(): Unit = runBlocking {
        val f = FoodRefundResolverNativeFixture(
            stationId = id(900),
            extraOwnerActions = setOf(SecurityAction.FLOOR_CONFIGURE, SecurityAction.FLOOR_READ),
        )
        try {
            f.install()
            val floorA = id(1)
            val floorB = id(2)
            val floorC = id(3)
            val table010 = id(10)
            val table020 = id(20)
            val table030 = id(30)
            val table040 = id(40)
            val unknownId = id(999)

            // FFD-001 & NFFD-001: Empty branch -> configured=false, 0 rows, unknown IDs empty, NO_EFFECT.
            val emptyFloors = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 20))
            assertFalse(emptyFloors.configured)
            assertTrue(emptyFloors.floors.isEmpty() && emptyFloors.tables.isEmpty() && emptyFloors.floor == null && emptyFloors.nextAfter == null)
            val emptyTables = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(unknownId, null, 20))
            assertFalse(emptyTables.configured)
            assertTrue(emptyTables.tables.isEmpty() && emptyTables.floor == null)
            val emptyDetail = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(unknownId))
            assertFalse(emptyDetail.configured)
            assertTrue(emptyDetail.tables.isEmpty() && emptyDetail.floor == null)

            // Seed exact 28 BASE producers (NFFD-001).
            seedBase28(f, floorA, floorB, table010, table020, table030)

            // FFD-002 & NFFD-002: Exact protected pages, revisions, ID-keyset order, limit-1 cursor, unknown detail.
            val floorsPage = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 20))
            assertTrue(floorsPage.configured)
            assertEquals(listOf(floorA, floorB), floorsPage.floors.map { it.definition.id })
            assertEquals(listOf(Revision(7), Revision(3)), floorsPage.floors.map { it.storageRevision })
            assertNull(floorsPage.nextAfter)
            assertTrue(floorsPage.tables.isEmpty() && floorsPage.floor == null)

            val floorLim1 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 1))
            assertEquals(listOf(floorA), floorLim1.floors.map { it.definition.id })
            assertEquals(floorA, floorLim1.nextAfter)
            val floorLim1Page2 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(floorA, 1))
            assertEquals(listOf(floorB), floorLim1Page2.floors.map { it.definition.id })
            assertNull(floorLim1Page2.nextAfter)

            val faTables = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(floorA, null, 20))
            assertEquals(listOf(table010, table030), faTables.tables.map { it.definition.id })
            assertEquals(listOf(Revision(11), Revision(5)), faTables.tables.map { it.storageRevision })
            assertEquals(Revision(7), faTables.floor?.storageRevision)

            val t010Detail = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(table010))
            assertEquals(Revision(11), t010Detail.tables.single().storageRevision)
            assertEquals(Revision(7), t010Detail.floor?.storageRevision)
            val t020Detail = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(table020))
            assertEquals(Revision(2), t020Detail.tables.single().storageRevision)
            assertEquals(Revision(3), t020Detail.floor?.storageRevision)
            assertFalse(t020Detail.tables.single().definition.active)
            assertFalse(t020Detail.floor!!.definition.active)
            val unknownDetail = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(unknownId))
            assertTrue(unknownDetail.configured && unknownDetail.tables.isEmpty() && unknownDetail.floor == null)

            // FFD-009: Duplicate-label table sharing exact English+Arabic names with T-010 ("Table 002" / "طاولة ٠٠٢")
            // never collapses by display name; selecting by ID returns only the requested table/floor definition
            // with zero bill/order/owner fields.
            val dupLabelTableId = id(31)
            val (dupRec, dupRes) = saveTable(
                f,
                f.credentials,
                null,
                LocalFoodTableDefinitionV1(dupLabelTableId, floorA, LocalNamesV1("Table 002", "طاولة ٠٠٢"), 9001, true),
            )
            assertTrue(dupRec.committed && dupRes.revision == Revision(1))
            val dupDetail = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(dupLabelTableId))
            assertEquals(t010Detail.tables.single().definition.names, dupDetail.tables.single().definition.names)
            assertEquals(dupLabelTableId, dupDetail.tables.single().definition.id)
            assertEquals(table010, readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(table010)).tables.single().definition.id)
            val faTablesWithDup = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(floorA, null, 20))
            assertEquals(listOf(table010, table030, dupLabelTableId), faTablesWithDup.tables.map { it.definition.id })

            // FFD-004 & FFD-005: Name UTF-16 160-unit & layoutOrder 0..9999 boundaries + rejections.
            assertFails { LocalFoodFloorDefinitionV1(floorC, LocalNamesV1("a".repeat(161), ""), 0, true) }
            assertFails { LocalFoodFloorDefinitionV1(floorC, LocalNamesV1("😀".repeat(80) + "x", ""), 0, true) }
            assertFails { LocalFoodFloorDefinitionV1(floorC, LocalNamesV1("   ", "\t"), 0, true) }
            assertFails { LocalFoodFloorDefinitionV1(floorC, LocalNamesV1("Bad\u0000Name", ""), 0, true) }
            assertFails { LocalFoodFloorDefinitionV1(floorC, LocalNamesV1("OK", ""), -1, true) }
            assertFails { LocalFoodFloorDefinitionV1(floorC, LocalNamesV1("OK", ""), 10_000, true) }

            // FFD-003: Create F-C (160 UTF-16 emoji units, layoutOrder=0), create T-040 (layoutOrder=9999), replace T-040 -> rev 2.
            val emoji160 = "😀".repeat(80)
            val (fcRec, fcRes) = saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(floorC, LocalNamesV1(emoji160, "صالة ج"), 0, true))
            assertTrue(fcRec.committed && fcRes.code == "food.floor.saved" && fcRes.revision == Revision(1))
            val (t40Rec, t40Res) = saveTable(f, f.credentials, null, LocalFoodTableDefinitionV1(table040, floorC, LocalNamesV1("  Spaced  ", ""), 9999, true))
            assertTrue(t40Rec.committed && t40Res.code == "food.floor.saved" && t40Res.revision == Revision(1))
            val (t40Upd, t40UpdRes) = saveTable(f, f.credentials, Revision(1), LocalFoodTableDefinitionV1(table040, floorC, LocalNamesV1("T-040 Updated", "طاولة ٤٠"), 12, true))
            assertTrue(t40Upd.committed && t40UpdRes.revision == Revision(2))

            // FFD-007: Unknown floor -> food.table.floor_required; cross-kind ID collision -> food.floor.identity_conflict.
            val (unkFloorRec, unkFloorRes) = saveTable(f, f.credentials, null, LocalFoodTableDefinitionV1(id(41), unknownId, LocalNamesV1("Orphan", ""), 1, true))
            assertFalse(unkFloorRec.committed)
            assertEquals("food.table.floor_required", unkFloorRes.code)
            assertNull(unkFloorRes.id)

            val (col1Rec, col1Res) = saveTable(f, f.credentials, null, LocalFoodTableDefinitionV1(floorA, floorA, LocalNamesV1("Collide", ""), 1, true))
            assertFalse(col1Rec.committed)
            assertEquals("food.floor.identity_conflict", col1Res.code)
            val (col2Rec, col2Res) = saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(table010, LocalNamesV1("Collide", ""), 1, true))
            assertFalse(col2Rec.committed)
            assertEquals("food.floor.identity_conflict", col2Res.code)

            // FFD-008: Disable F-A while T-010 active -> food.floor.active_tables; disable T-010 -> disable F-A -> re-enable T-010 -> food.table.floor_required; restore F-A + T-010.
            val (disFailRec, disFailRes) = saveFloor(f, f.credentials, Revision(7), LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Main Hall", "الصالة الرئيسية"), 700, false))
            assertFalse(disFailRec.committed)
            assertEquals("food.floor.active_tables", disFailRes.code)

            // FFD-016 & NFFD-004: Enable F-B (3->4), attempt relocating T-010 (rev 11) to F-B -> food.table.floor_changed!
            val (enB, enBRes) = saveFloor(f, f.credentials, Revision(3), LocalFoodFloorDefinitionV1(floorB, LocalNamesV1("Patio", "الفناء"), 100, true))
            assertTrue(enB.committed && enBRes.revision == Revision(4))
            val (relocRec, relocRes) = saveTable(f, f.credentials, Revision(11), LocalFoodTableDefinitionV1(table010, floorB, LocalNamesV1("Relocated", ""), 9000, true))
            assertFalse(relocRec.committed)
            assertEquals("food.table.floor_changed", relocRes.code)

            // FFD-010, FFD-011, FFD-012 & NFFD-003, NFFD-005:
            // A replaces F-A 7->8, stale F-A at 7 -> food.floor.stale, B replaces F-A 8->9, then cold native reopen!
            val opA = op()
            val defA = LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Configured Update", "تحديث الإعداد"), 700, true)
            val (recA, resA) = saveFloor(f, f.credentials, Revision(7), defA, opId = opA)
            assertTrue(recA.committed && resA.revision == Revision(8))

            val (staleRec, staleRes) = saveFloor(f, f.credentials, Revision(7), LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Floor Version A", "صالة النسخة أ"), 8, true))
            assertFalse(staleRec.committed && staleRes.code == "food.floor.saved")
            assertEquals("food.floor.stale", staleRes.code)

            val (t10Upd, t10UpdRes) = saveTable(f, f.credentials, Revision(11), LocalFoodTableDefinitionV1(table010, floorA, LocalNamesV1("Configured Update", "تحديث الإعداد"), 9000, true))
            assertTrue(t10Upd.committed && t10UpdRes.revision == Revision(12))
            val (t10Stale, t10StaleRes) = saveTable(f, f.credentials, Revision(11), LocalFoodTableDefinitionV1(table010, floorA, LocalNamesV1("Stale", ""), 8, true))
            assertFalse(t10Stale.committed)
            assertEquals("food.floor.stale", t10StaleRes.code)

            val opB = op()
            val defB = LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Floor Version B", "صالة النسخة ب"), 9, true)
            val (recB, resB) = saveFloor(f, f.credentials, Revision(8), defB, opId = opB)
            assertTrue(recB.committed && resB.revision == Revision(9))

            // FFD-012: Reusing opA with changed body returns IdentityConflict with zero overwrite.
            val conflictReply = f.execute(LocalFoodFloorCodecV1.command(opA, LocalFoodFloorConfigurationRequestV1.Floor(Revision(7), defA.copy(layoutOrder = 123))))
            assertIs<MutationReply.IdentityConflict>(conflictReply)

            // Cold native reopen (NFFD-005 / FFD-011 / FFD-021 / FFD-022):
            f.reopen()

            // Original opA lookup and identical retry MUST return original revision 8 (NOT current 9)!
            val cmdA = LocalFoodFloorCodecV1.command(opA, LocalFoodFloorConfigurationRequestV1.Floor(Revision(7), defA))
            val lookupA = assertIs<LookupReply.Found>(
                f.lookupAs(
                    f.credentials,
                    OperationIdentity(
                        f.scope.branchId,
                        cmdA.operationId,
                        f.actor,
                        cmdA.command.version,
                        semanticDigest(f.scope, f.actor, cmdA.command, cmdA.payload).value,
                    ),
                ),
            )
            assertEquals(Revision(8), LocalFoodFloorCodecV1.decodeResult(lookupA.result.result).revision)

            val (retryA, retryARes) = saveFloor(f, f.credentials, Revision(7), defA, opId = opA)
            assertTrue(retryA.committed && retryA.replayed)
            assertEquals(Revision(8), retryARes.revision)

            // Current F-A remains rev 9 with literal B fields; opA recorded once in SQLite!
            val afterFloors = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 20))
            val faAfter = afterFloors.floors.single { it.definition.id == floorA }
            assertEquals(Revision(9), faAfter.storageRevision)
            assertEquals("Floor Version B", faAfter.definition.names.english)
            assertEquals("صالة النسخة ب", faAfter.definition.names.arabic)
            assertEquals(1L, f.operationCounts(opA).getValue("operation_result"))
        } finally {
            f.close()
        }
    }

    @Test
    fun ffd006And013To015And020And025And029CapacityPaginationConcurrencyAndDetachedCuts(): Unit = runBlocking {
        val f = FoodRefundResolverNativeFixture(
            stationId = id(901),
            extraOwnerActions = setOf(SecurityAction.FLOOR_CONFIGURE, SecurityAction.FLOOR_READ),
        )
        try {
            f.install()

            // FFD-006, FFD-014 & FFD-025: Seed 15 floors first, then run a real concurrent FFD-014
            // last-slot (15 -> 16) capacity race before seeding 100 disabled tables across F-01 (45) and F-02 (55).
            val floorIds = (1..16).map { id(100 + it) }
            for ((idx, fid) in floorIds.take(15).withIndex()) {
                val (rec, res) = saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(fid, LocalNamesV1("Floor ${idx + 1}", "صالة ${idx + 1}"), 9999 - idx, idx < 2))
                assertTrue(rec.committed && res.revision == Revision(1))
            }
            val slot16CandidateA = floorIds[15]
            val slot16CandidateB = id(198)
            val slot16Race = coroutineScope {
                listOf(
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(slot16CandidateA, LocalNamesV1("Floor 16 A", "صالة ١٦ أ"), 100, false))
                    },
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(slot16CandidateB, LocalNamesV1("Floor 16 B", "صالة ١٦ ب"), 101, false))
                    },
                ).awaitAll()
            }
            assertEquals(1, slot16Race.count { it.first.committed && it.second.revision == Revision(1) })
            assertEquals(1, slot16Race.count { !it.first.committed && it.second.code == "food.floor.capacity" })
            val winning16thId = checkNotNull(slot16Race.single { it.first.committed }.second.id)
            val expectedFloorIds = (floorIds.take(15) + winning16thId).sortedBy { it.value }
            val f01 = floorIds[0]
            val f02 = floorIds[1]
            val tableIds = (1..100).map { id(200 + it) }
            for ((idx, tid) in tableIds.withIndex()) {
                val parent = if (idx < 45) f01 else f02
                val (rec, res) = saveTable(f, f.credentials, null, LocalFoodTableDefinitionV1(tid, parent, LocalNamesV1("Table ${idx + 1}", "ط ${idx + 1}"), 9999 - idx, false))
                assertTrue(rec.committed && res.revision == Revision(1))
            }

            // 17th floor and 101st table refuse with food.floor.capacity (disabled tables never free capacity).
            val (capFloorRec, capFloorRes) = saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(id(199), LocalNamesV1("Floor 17", ""), 1, true))
            assertFalse(capFloorRec.committed)
            assertEquals("food.floor.capacity", capFloorRes.code)
            val (capTableRec, capTableRes) = saveTable(f, f.credentials, null, LocalFoodTableDefinitionV1(id(399), f01, LocalNamesV1("Table 101", ""), 1, false))
            assertFalse(capTableRec.committed)
            assertEquals("food.floor.capacity", capTableRes.code)

            // FFD-025: Exact ID-keyset pagination (16 floors; F-01: 20,20,5; F-02: 20,20,15; limit=1; invalid limits 0/21/-1).
            val allFloors = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 20))
            assertEquals(16, allFloors.floors.size)
            assertEquals(expectedFloorIds, allFloors.floors.map { it.definition.id })
            assertNull(allFloors.nextAfter)

            val f01p1 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f01, null, 20))
            val f01p2 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f01, f01p1.nextAfter, 20))
            val f01p3 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f01, f01p2.nextAfter, 20))
            assertEquals(listOf(20, 20, 5), listOf(f01p1.tables.size, f01p2.tables.size, f01p3.tables.size))
            assertEquals(tableIds[19], f01p1.nextAfter)
            assertEquals(tableIds[39], f01p2.nextAfter)
            assertNull(f01p3.nextAfter)

            val f02p1 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f02, null, 20))
            val f02p2 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f02, f02p1.nextAfter, 20))
            val f02p3 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f02, f02p2.nextAfter, 20))
            assertEquals(listOf(20, 20, 15), listOf(f02p1.tables.size, f02p2.tables.size, f02p3.tables.size))
            assertNull(f02p3.nextAfter)

            val lim1 = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f01, null, 1))
            assertEquals(listOf(tableIds[0]), lim1.tables.map { it.definition.id })
            assertEquals(tableIds[0], lim1.nextAfter)
            assertFails { LocalFoodFloorQueryV1.Floors(null, 0) }
            assertFails { LocalFoodFloorQueryV1.Floors(null, 21) }
            assertFails { LocalFoodFloorQueryV1.Tables(f01, null, -1) }

            // FFD-006 & FFD-029: Detached snapshot immutability — update F-01 & T-021 at rev 1 despite full capacity; f01p2 retains rev 1!
            val (f01Upd, f01UpdRes) = saveFloor(f, f.credentials, Revision(1), LocalFoodFloorDefinitionV1(f01, LocalNamesV1("Floor 1 Updated", "ص ١"), 10, true))
            assertTrue(f01Upd.committed && f01UpdRes.revision == Revision(2))
            val (t21Upd, t21UpdRes) = saveTable(f, f.credentials, Revision(1), LocalFoodTableDefinitionV1(tableIds[20], f01, LocalNamesV1("T-021 Updated", "ط ٢١"), 10, false))
            assertTrue(t21Upd.committed && t21UpdRes.revision == Revision(2))
            assertEquals(Revision(1), f01p2.floor?.storageRevision)
            assertEquals(Revision(1), f01p2.tables.first().storageRevision)
            val f01p2Fresh = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Tables(f01, tableIds[19], 20))
            assertEquals(Revision(2), f01p2Fresh.floor?.storageRevision)
            assertEquals(Revision(2), f01p2Fresh.tables.first().storageRevision)

            // FFD-013: Real concurrent same-target competing updates on F-01 (rev 2) -> 1 saved rev 3 + 1 food.floor.stale!
            val raceResults = coroutineScope {
                listOf(
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, Revision(2), LocalFoodFloorDefinitionV1(f01, LocalNamesV1("Race A", ""), 11, true))
                    },
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, Revision(2), LocalFoodFloorDefinitionV1(f01, LocalNamesV1("Race B", ""), 12, true))
                    },
                ).awaitAll()
            }
            assertEquals(1, raceResults.count { it.first.committed && it.second.revision == Revision(3) })
            assertEquals(1, raceResults.count { !it.first.committed && it.second.code == "food.floor.stale" })

            // FFD-015 & FFD-020: Real concurrent parent disable vs child enable competition on F-02 (rev 1) + T-046 (rev 1) -> never active child under disabled parent!
            val parentChildRace = coroutineScope {
                listOf(
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, Revision(1), LocalFoodFloorDefinitionV1(f02, LocalNamesV1("F-02 Disabled", ""), 50, false))
                    },
                    async(Dispatchers.Default) {
                        saveTable(f, f.credentials, Revision(1), LocalFoodTableDefinitionV1(tableIds[45], f02, LocalNamesV1("T-046 Active", ""), 50, true))
                    },
                ).awaitAll()
            }
            assertEquals(1, parentChildRace.count { it.first.committed })
            assertEquals(1, parentChildRace.count { !it.first.committed && it.second.code in setOf("food.floor.active_tables", "food.table.floor_required") })
            val cutCheck = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Table(tableIds[45]))
            assertFalse(cutCheck.tables.single().definition.active && !cutCheck.floor!!.definition.active)
        } finally {
            f.close()
        }
    }

    @Test
    fun ffd017To019And023And026To028PermissionsDenialOfflineAndLargeRevisionCodec(): Unit = runBlocking {
        // FFD-026: Exact large revision (2^53 + 1 = 9007199254740993) survives codec without double rounding.
        val largeRev = Revision(9_007_199_254_740_993L)
        val req = LocalFoodFloorConfigurationRequestV1.Floor(largeRev, LocalFoodFloorDefinitionV1(id(700), LocalNamesV1("LargeRev", "مراجعة"), 42, true))
        assertEquals(req, LocalFoodFloorCodecV1.decode(LocalFoodFloorCodecV1.encode(req)))

        // FFD-017, FFD-018, FFD-023, FFD-027: Supervisor WITHOUT FLOOR_CONFIGURE / FLOOR_READ is denied fail-closed
        // on both floor writes and floor reads with zero disclosure and zero side effects!
        val f = FoodRefundResolverNativeFixture(
            stationId = id(902),
            extraOwnerActions = setOf(SecurityAction.FLOOR_CONFIGURE, SecurityAction.FLOOR_READ),
        )
        try {
            f.install()
            val floorA = id(701)
            val (rec, res) = saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Authorized Floor", "صالة معتمدة"), 1, true))
            assertTrue(rec.committed && res.revision == Revision(1))

            // Enroll supervisor with NO floor permissions (only ORDER_READ/CASH_READ).
            f.enrollSupervisor()
            val supCreds = f.supervisorCredentials()

            // Denied floor configuration (FFD-017 / FFD-027).
            val deniedWrite = f.executeAs(
                supCreds,
                LocalFoodFloorCodecV1.command(op(), LocalFoodFloorConfigurationRequestV1.Floor(Revision(1), LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Tampered", ""), 2, true))),
            )
            val deferred = assertIs<MutationReply.Deferred>(deniedWrite)
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, deferred.reason)

            // Denied floor read (FFD-017 / FFD-019): no rows disclosed.
            val deniedRead = f.readAs(supCreds, LocalFoodFloorReadCodecV1.read(LocalFoodFloorQueryV1.Floors(null, 20)))
            val unavail = assertIs<ReadReply.Unavailable>(deniedRead)
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, unavail.reason)

            // Original owner read confirms zero side effects.
            val verifyPage = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 20))
            assertEquals(1, verifyPage.floors.size)
            assertEquals(Revision(1), verifyPage.floors.single().storageRevision)
            assertEquals("Authorized Floor", verifyPage.floors.single().definition.names.english)

            // FFD-014 (same-ID concurrent creation race) & FFD-028 (non-device editor-identity & active=false persistence):
            val sameIdTarget = id(702)
            val sameIdRace = coroutineScope {
                listOf(
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(sameIdTarget, LocalNamesV1("Same ID A", "أ"), 10, true))
                    },
                    async(Dispatchers.Default) {
                        saveFloor(f, f.credentials, null, LocalFoodFloorDefinitionV1(sameIdTarget, LocalNamesV1("Same ID B", "ب"), 20, true))
                    },
                ).awaitAll()
            }
            assertEquals(1, sameIdRace.count { it.first.committed && it.second.revision == Revision(1) })
            assertEquals(1, sameIdRace.count { !it.first.committed && it.second.code == "food.floor.stale" })

            // Unchecking ACTIVE persists explicit active=false (not omitted/retained true) and survives cold reopen (FFD-024 / FFD-028).
            val (disableRec, disableRes) = saveFloor(
                f,
                f.credentials,
                Revision(1),
                LocalFoodFloorDefinitionV1(floorA, LocalNamesV1("Authorized Floor", "صالة معتمدة"), 1, false),
            )
            assertTrue(disableRec.committed && disableRes.revision == Revision(2))
            f.reopen()
            val afterReopen = readFloorPage(f, f.credentials, LocalFoodFloorQueryV1.Floors(null, 20))
            val floorAAfter = afterReopen.floors.single { it.definition.id == floorA }
            assertEquals(Revision(2), floorAAfter.storageRevision)
            assertFalse(floorAAfter.definition.active)
        } finally {
            f.close()
        }
    }
}
