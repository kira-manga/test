package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

private val desktopMasterRoomWarmed = AtomicBoolean(false)

/**
 * Pure ephemeral in-memory Room/SQLite DAO warmup executed once per desktop JVM process during
 * operational open. Uses an isolated `:memory:` MasterRoomDatabase (never touching the real
 * on-disk `master.db`) and closes it immediately in `finally`, pre-loading Room `_Impl` DAO
 * classes, BundledSQLiteDriver JNI prepared-statement bindings, and coroutine transaction frames
 * before the first fresh-process checkout executes.
 */
internal suspend fun warmDesktopMasterRoomDaos() {
    if (!desktopMasterRoomWarmed.compareAndSet(false, true)) return
    val db = Room.inMemoryDatabaseBuilder<MasterRoomDatabase>(factory = MasterRoomConstructor::initialize)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.Default)
        .build()
    try {
        val dao = db.facts()
        val secDao = db.localSecurity()
        val issDao = db.localAccessIssuance()
        val scope = "019ad62c-d830-7000-8000-000000000901/019ad62c-d830-7000-8000-000000000902/019ad62c-d830-7000-8000-000000000903"
        val assignId = "019ad62c-d830-7000-8000-000000000904"
        val devId = "019ad62c-d830-7000-8000-000000000905"
        val actorId = "019ad62c-d830-7000-8000-000000000906"
        val authId = "019ad62c-d830-7000-8000-000000000907"
        val keyId = "019ad62c-d830-7000-8000-000000000908"
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val blob = ByteArray(128) { (it and 0x7F).toByte() }
        val blobHash = com.ukkera.pos.security.sha256(blob).value
        val hashA = blobHash
        val hashB = blobHash
        val aggId = "019ad62c-d830-7000-8000-000000000910"
        val posId = "019ad62c-d830-7000-8000-000000000911"
        val resId = "019ad62c-d830-7000-8000-000000000912"
        val allocId = "019ad62c-d830-7000-8000-000000000913"
        val valId = "019ad62c-d830-7000-8000-000000000914"
        val skuId = "019ad62c-d830-7000-8000-000000000915"
        val whId = "019ad62c-d830-7000-8000-000000000916"
        val at = "2026-08-01T08:00:00Z"

        db.useWriterConnection { conn ->
            conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                dao.insertBranch(BranchRow(scope, assignId, devId, 1L, 0L, 0L, hashA, true, "{}"))
                dao.insertAggregate(AggregateRow(scope, "sales.order", aggId, 1L, "sales.order/v1", blob, hashA))
                dao.insertAggregate(AggregateRow(scope, "stock.position", posId, 1L, "stock.position/v2", blob, hashA))
                dao.insertAggregate(AggregateRow(scope, "stock.reservation", resId, 1L, "stock.reservation/v2", blob, hashA))
                dao.insertAggregate(AggregateRow(scope, "stock.allocation", allocId, 1L, "stock.allocation/v2", blob, hashA))
                dao.insertAggregate(AggregateRow(scope, "stock.value.event", valId, 1L, "stock.value/v2", blob, hashA))
                secDao.insertAccount(ProtectedLocalAccountRow(scope, actorId, 1, 1, "AES-256-GCM", 1L, keyId, nonce, blob))
                secDao.insertPolicy(ProtectedEffectivePolicyRow(scope, actorId, 1, 1, "AES-256-GCM", 1L, keyId, nonce, blob))
                secDao.insertAdmission(ProtectedDeviceAdmissionRow(scope, devId, 1, 1, "AES-256-GCM", 1L, keyId, nonce, blob))
                issDao.insert(ProtectedLocalAccessIssuanceRow(scope, authId, 1, 1, "AES-256-GCM", 0L, keyId, nonce, blob))
            }
        }
        repeat(48) { idx ->
            val seq = (idx + 1).toLong()
            val opId = "019ad62c-d830-7000-8000-00000000%04x".format(0x1000 + idx)
            val claimKey = "warm.claim.$idx"
            db.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    dao.branch(scope)
                    secDao.accountMetadata(scope, actorId)
                    secDao.account(scope, actorId)
                    secDao.policyMetadata(scope, actorId)
                    secDao.policy(scope, actorId)
                    secDao.admissionMetadata(scope, devId)
                    secDao.admission(scope, devId)
                    issDao.metadata(scope, authId)
                    issDao.read(scope, authId)
                    dao.advance(scope, idx.toLong(), seq, seq, hashB)
                    dao.insertOperation(
                        OperationRow(
                            scope, opId, actorId, "sales.collection.stock", 2, hashA,
                            "COMMITTED", blob, hashB, seq, 1L, at, authId, 1L,
                        ),
                    )
                    dao.operation(scope, opId)
                    dao.retainedOperationMetadata(scope, opId)
                    dao.aggregate(scope, "sales.order", aggId)
                    dao.currentAggregateMetadata(scope, "sales.order", aggId)
                    dao.aggregateKeys(scope, "sales.order", null, 5)
                    dao.replaceAggregate(scope, "sales.order", aggId, seq, seq + 1L, "sales.order/v1", blob, hashB)
                    dao.insertClaim(ClaimRow(scope, "sales.claim", claimKey, aggId))
                    dao.claim(scope, "sales.claim", claimKey)
                    dao.currentClaimStorageValid(scope, "sales.claim", claimKey)
                    dao.releaseClaim(scope, "sales.claim", claimKey, aggId)
                    dao.insertJournal(JournalRow(scope, seq, opId, assignId, 1L, hashA, hashB, blob))
                    dao.retainedJournalMetadata(scope, opId)
                    dao.retainedJournal(scope, opId)
                    dao.insertAudit(AuditRow(opId, scope, opId, "COMMAND_APPLY", actorId, actorId, 1L, at, hashB))
                    dao.insertOutbox(listOf(OutboxRow(scope, opId, 1, "display", blob, hashB)))
                    dao.outboxIntent(scope, opId, 1)
                    // Warm raw SQLiteConnection.prepare() paths for streamed journal fragments,
                    // state-tree nodes, stock relational indexes, and runtime history tables.
                    conn.usePrepared(
                        "INSERT INTO journal_fragment_v2 (scope, operationId, ordinal, byteCount, payload, payloadHash) VALUES (?, ?, ?, ?, ?, ?)",
                    ) { st ->
                        st.bindText(1, scope)
                        st.bindText(2, opId)
                        st.bindLong(3, 0L)
                        st.bindLong(4, blob.size.toLong())
                        st.bindBlob(5, blob)
                        st.bindText(6, hashB)
                        st.step()
                    }
                    conn.usePrepared(
                        "SELECT ordinal, byteCount, payload, payloadHash FROM journal_fragment_v2 WHERE scope = ? AND operationId = ? ORDER BY ordinal",
                    ) { st ->
                        st.bindText(1, scope)
                        st.bindText(2, opId)
                        while (st.step()) {
                            st.getLong(0); st.getLong(1); st.getBlob(2); st.getText(3)
                        }
                    }
                    conn.usePrepared(
                        "INSERT OR REPLACE INTO runtime_history_state_node_v1 (location, digest, bytes) VALUES (?, ?, ?)",
                    ) { st ->
                        st.bindBlob(1, nonce)
                        st.bindText(2, hashB)
                        st.bindBlob(3, blob)
                        st.step()
                    }
                    conn.usePrepared("SELECT digest, bytes FROM runtime_history_state_node_v1 WHERE location = ?") { st ->
                        st.bindBlob(1, nonce)
                        if (st.step()) { st.getText(0); st.getBlob(1) }
                    }
                    conn.usePrepared(
                        "INSERT OR REPLACE INTO runtime_history_ordinary_commit_witness_v1 (singleton, sequence, bytes) VALUES (?, ?, ?)",
                    ) { st ->
                        st.bindLong(1, 1L)
                        st.bindLong(2, seq)
                        st.bindBlob(3, blob)
                        st.step()
                    }
                    conn.usePrepared("SELECT sequence, bytes FROM runtime_history_ordinary_commit_witness_v1 WHERE singleton = 1") { st ->
                        if (st.step()) { st.getLong(0); st.getBlob(1) }
                    }
                    conn.usePrepared(
                        "INSERT OR REPLACE INTO stock_position_index_v2 (scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash, skuId, warehouseId, ownership, ownerId, custody, lotId, serialId, expiryMillis, expiryOrder) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, "stock.position"); st.bindText(3, posId)
                        st.bindLong(4, seq); st.bindText(5, opId); st.bindText(6, hashB)
                        st.bindText(7, skuId); st.bindText(8, whId); st.bindLong(9, 1L)
                        st.bindText(10, ""); st.bindLong(11, 1L); st.bindText(12, "")
                        st.bindText(13, ""); st.bindNull(14); st.bindLong(15, Long.MAX_VALUE)
                        st.step()
                    }
                    conn.usePrepared(
                        "SELECT recordId, aggregateGeneration, producerOperationId, payloadHash FROM stock_position_index_v2 WHERE scope = ? AND skuId = ? AND warehouseId = ? ORDER BY expiryOrder, lotId, serialId, recordId LIMIT 8",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, skuId); st.bindText(3, whId)
                        while (st.step()) { st.getText(0); st.getLong(1); st.getText(2); st.getText(3) }
                    }
                    conn.usePrepared(
                        "INSERT OR REPLACE INTO stock_reservation_index_v2 (scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash, orderId, collectionId, originalActorId, status, exposure, expiresAtMillis) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, "stock.reservation"); st.bindText(3, resId)
                        st.bindLong(4, seq); st.bindText(5, opId); st.bindText(6, hashB)
                        st.bindText(7, aggId); st.bindText(8, aggId); st.bindText(9, actorId)
                        st.bindLong(10, 1L); st.bindLong(11, 1L); st.bindLong(12, 1_800_000_000_000L)
                        st.step()
                    }
                    conn.usePrepared(
                        "SELECT recordId, aggregateGeneration, status, exposure FROM stock_reservation_index_v2 WHERE scope = ? AND collectionId = ? ORDER BY recordId LIMIT 8",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, aggId)
                        while (st.step()) { st.getText(0); st.getLong(1); st.getLong(2); st.getLong(3) }
                    }
                    conn.usePrepared(
                        "INSERT OR REPLACE INTO stock_allocation_index_v2 (scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash, reservationId, allocationId, lineId, positionId, holdReason) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, "stock.allocation"); st.bindText(3, allocId)
                        st.bindLong(4, seq); st.bindText(5, opId); st.bindText(6, hashB)
                        st.bindText(7, resId); st.bindText(8, allocId); st.bindText(9, aggId)
                        st.bindText(10, posId); st.bindLong(11, 0L)
                        st.step()
                    }
                    conn.usePrepared(
                        "SELECT recordId, positionId, lineId FROM stock_allocation_index_v2 WHERE scope = ? AND reservationId = ? ORDER BY recordKind, lineId, recordId LIMIT 8",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, resId)
                        while (st.step()) { st.getText(0); st.getText(1); st.getText(2) }
                    }
                    conn.usePrepared(
                        "INSERT OR REPLACE INTO stock_value_index_v2 (scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash, poolId, sourceId, parentEventId, issueId, allocationId, linkedPoolId, eventOrdinal) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, "stock.value.event"); st.bindText(3, valId)
                        st.bindLong(4, seq); st.bindText(5, opId); st.bindText(6, hashB)
                        st.bindText(7, skuId); st.bindText(8, opId); st.bindText(9, "")
                        st.bindText(10, resId); st.bindText(11, allocId); st.bindText(12, ""); st.bindLong(13, seq)
                        st.step()
                    }
                    conn.usePrepared(
                        "SELECT recordId, eventOrdinal FROM stock_value_index_v2 WHERE scope = ? AND poolId = ? ORDER BY eventOrdinal, recordKind, recordId LIMIT 8",
                    ) { st ->
                        st.bindText(1, scope); st.bindText(2, skuId)
                        while (st.step()) { st.getText(0); st.getLong(1) }
                    }
                    if (idx < 16) {
                        conn.usePrepared("CREATE TEMP TABLE IF NOT EXISTS warm_plan_spool (k TEXT PRIMARY KEY, v BLOB)") { it.step() }
                        conn.usePrepared("INSERT OR REPLACE INTO warm_plan_spool (k, v) VALUES (?, ?)") { st ->
                            st.bindText(1, opId); st.bindBlob(2, blob); st.step()
                        }
                        conn.usePrepared("SELECT k, v FROM warm_plan_spool WHERE k = ?") { st ->
                            st.bindText(1, opId); if (st.step()) { st.getText(0); st.getBlob(1) }
                        }
                        conn.usePrepared("DROP TABLE IF EXISTS warm_plan_spool") { it.step() }
                    }
                }
            }
        }
        repeat(32) {
            db.useReaderConnection { _ ->
                dao.branch(scope)
                dao.aggregate(scope, "sales.order", aggId)
                dao.aggregate(scope, "stock.position", posId)
                secDao.account(scope, actorId)
                secDao.policy(scope, actorId)
                secDao.admission(scope, devId)
                issDao.read(scope, authId)
            }
        }
        // Warm StockRelationalDao + RetainedOriginalReader (withLiteralRevalidationBatch /
        // observeHistoricalPaymentProof) directly on this isolated :memory: DB to trigger C1/C2
        // JIT compilation of the exact read/revalidation hot path before the first fresh checkout.
        try {
            val branchScope = BranchScope(
                DomainId("019ad62c-d830-7000-8000-000000000901"),
                DomainId("019ad62c-d830-7000-8000-000000000902"),
                DomainId("019ad62c-d830-7000-8000-000000000903"),
            )
            val authority = AuthorityIdentity(
                DomainId(assignId),
                DomainId(devId),
                com.ukkera.pos.types.Revision(1L),
            )
            val ephemeralStore = AtomicMasterStore(
                database = db,
                scope = branchScope,
                authority = authority,
                handlers = emptyList(),
                authorizationSource = TransactionAuthorizationSource { _, _ -> error("warmup") },
                runtimeVerifier = object : MasterRuntimeVerifier {
                    override suspend fun writer(observation: BranchObservation): RuntimeVerification = error("warmup")
                    override suspend fun absentOperation(
                        observation: BranchObservation,
                        identity: com.ukkera.pos.recovery.OperationIdentity,
                    ): RuntimeVerification = error("warmup")
                },
                clock = MasterClock { UtcInstant(Instant.parse(at)) },
            )
            val aggDomainId = DomainId(aggId)
            val posDomainId = DomainId(posId)
            val resDomainId = DomainId(resId)
            val skuDomainId = DomainId(skuId)
            val whDomainId = DomainId(whId)
            val missingOp = OperationId("019ad62c-d830-7000-8000-00000000ffff")
            repeat(64) {
                db.useWriterConnection { conn ->
                    conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(ephemeralStore, branchScope, DomainId.random(), conn, currentCoroutineContext())
                        val stockDao = StockRelationalDao(loan)
                        val reader = RetainedOriginalReader(loan)
                        try {
                            stockDao.aggregate(AggregateKey("sales.order", aggDomainId))
                            stockDao.aggregate(AggregateKey("stock.position", posDomainId))
                            stockDao.claim(ClaimKey("sales.claim", "warm.claim.0"))
                            stockDao.aggregateKeys("sales.order", null)
                            stockDao.index(AggregateKey("stock.position", posDomainId))
                            stockDao.page(StockQueryV2.Positions(skuDomainId, whDomainId), null)
                            stockDao.page(StockQueryV2.CollectionReservations(aggDomainId), null)
                            stockDao.page(StockQueryV2.ReservationMembers(resDomainId), null)
                            stockDao.page(StockQueryV2.PoolValues(skuDomainId), null)
                            stockDao.validatedIndexCount()
                            reader.withLiteralRevalidationBatch {
                                reader.observeHistoricalPaymentProof {
                                    reader.read(missingOp)
                                }
                            }
                        } finally {
                            loan.finishNow()
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
        }
        // Warm pure in-memory JCE crypto (SHA-256, AES-256-GCM, ECDSA P-256), JSON codecs,
        // RuntimeHistoryCodecV2, and RuntimeStateTreeV1 + RoomRuntimeHistoryStateNodes on this
        // isolated :memory: DB so C1/C2 JIT compiles the Merkle/signing/codec hot paths before
        // the first fresh-process checkout executes.
        runCatching { warmDesktopCryptoAndCodecsInMemory(scope, aggId, blob, hashA, hashB) }
        try {
            warmDesktopStateTreeInMemory(db)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
        }
    } finally {
        db.close()
    }
}

private fun warmDesktopCryptoAndCodecsInMemory(
    scope: String,
    aggId: String,
    blob: ByteArray,
    hashA: String,
    hashB: String,
) {
    val sample = ByteArray(1024) { (it * 31 + 7).toByte() }
    repeat(256) { i ->
        sample[0] = i.toByte()
        sha256(sample)
    }
    val aesKey = SecretKeySpec(ByteArray(32) { (it + 11).toByte() }, "AES")
    val iv = ByteArray(12) { (it + 3).toByte() }
    val aad = "ukkera.pos.warmup/aad/v1".encodeToByteArray()
    val enc = Cipher.getInstance("AES/GCM/NoPadding")
    val dec = Cipher.getInstance("AES/GCM/NoPadding")
    repeat(128) { i ->
        iv[11] = i.toByte()
        val spec = GCMParameterSpec(128, iv)
        enc.init(Cipher.ENCRYPT_MODE, aesKey, spec)
        enc.updateAAD(aad)
        val ct = enc.doFinal(sample)
        dec.init(Cipher.DECRYPT_MODE, aesKey, spec)
        dec.updateAAD(aad)
        dec.doFinal(ct)
    }
    val kpg = KeyPairGenerator.getInstance("EC")
    kpg.initialize(ECGenParameterSpec("secp256r1"))
    val kp = kpg.generateKeyPair()
    val signer = Signature.getInstance("SHA256withECDSA")
    val verifier = Signature.getInstance("SHA256withECDSA")
    repeat(32) { i ->
        sample[1] = i.toByte()
        signer.initSign(kp.private)
        signer.update(sample)
        val sig = signer.sign()
        verifier.initVerify(kp.public)
        verifier.update(sample)
        verifier.verify(sig)
    }
    val keyBytes = RuntimeHistoryRowCodecV2.encodeKey(
        RuntimeHistoryTableV2.AGGREGATE,
        listOf(
            NativeHistoryPhysicalCellV2.Text(scope.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text("sales.order".encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(aggId.encodeToByteArray()),
        ),
    )
    val versionRow = RuntimeHistoryRowVersionRowV2(
        sequence = 1L,
        ordinal = 0,
        tableTag = RuntimeHistoryTableV2.AGGREGATE.tag,
        key = keyBytes,
        version = 1L,
        previousSequence = null,
        previousOrdinal = null,
        previousVersion = null,
        mutationKind = RuntimeHistoryMutationKindV2.INSERT.tag,
        beforeRowId = null,
        beforeDigest = null,
        afterRowId = 1L,
        afterDigest = hashA,
        afterKind = RuntimeHistoryAfterKindV2.IMAGE.tag,
        imageOffset = 0L,
        imageBytes = blob.size,
    )
    repeat(128) {
        val encoded = RuntimeHistoryCodecV2.encodeMutation(versionRow)
        RuntimeHistoryCodecV2.decodeMutation(encoded)
    }
    val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }
    val obj = JsonObject(
        mapOf(
            "id" to JsonPrimitive("019ad62c-d830-7000-8000-000000000910"),
            "digest" to JsonPrimitive(hashB),
            "minor" to JsonPrimitive(11400L),
            "currency" to JsonPrimitive("EGP"),
            "committed" to JsonPrimitive(true),
        ),
    )
    repeat(128) {
        val text = json.encodeToString(JsonObject.serializer(), obj)
        json.parseToJsonElement(text)
    }
}

private suspend fun warmDesktopStateTreeInMemory(db: MasterRoomDatabase) {
    db.useWriterConnection { conn ->
        conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
            conn.usePrepared("DELETE FROM runtime_history_state_node_v1") { it.step() }
            val nodes = RoomRuntimeHistoryStateNodes(conn, frameCacheEnabled = true)
            var root = RuntimeStateTreeRootV1.EMPTY
            val keys = ArrayList<RuntimeStateTreeKeyV1>(64)
            val values = ArrayList<ByteArray>(64)
            for (batch in 0 until 8) {
                val inserts = ArrayList<RuntimeStateTreeMutationV1>(8)
                for (j in 0 until 8) {
                    val idx = batch * 8 + j
                    val key = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) {
                        text("sales.order")
                        text("019ad62c-d830-7000-8000-00000001%04x".format(idx))
                    }
                    val value = ByteArray(96) { ((idx + it) and 0x7F).toByte() }
                    keys += key
                    values += value
                    inserts += RuntimeStateTreeMutationV1.Put.insert(key, value)
                }
                root = nodes.applyMutations(root, inserts).newRoot
            }
            for (batch in 0 until 8) {
                val updates = ArrayList<RuntimeStateTreeMutationV1>(8)
                for (j in 0 until 8) {
                    val idx = batch * 8 + j
                    val nextVal = ByteArray(96) { ((idx + it + 17) and 0x7F).toByte() }
                    updates += RuntimeStateTreeMutationV1.Put.update(keys[idx], values[idx], nextVal)
                    values[idx] = nextVal
                }
                root = nodes.applyMutations(root, updates).newRoot
            }
            for (idx in keys.indices) {
                nodes.readPoint(root, keys[idx])
            }
            val prefix = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.AGGREGATE) {
                text("sales.order")
            }
            repeat(16) {
                nodes.lastInRange(root, prefix.toRange())
            }
            for (batch in 0 until 4) {
                val deletes = ArrayList<RuntimeStateTreeMutationV1>(8)
                for (j in 0 until 8) {
                    val idx = batch * 8 + j
                    deletes += RuntimeStateTreeMutationV1.Delete.of(keys[idx], values[idx])
                }
                root = nodes.applyMutations(root, deletes).newRoot
            }
            nodes.clearFrameCache()
        }
        // Warm LZ4 storage-blob compression/decompression JIT paths (#717 / #198).
        val sample = ByteArray(4096) { ((it / 16) and 0x3F).toByte() }
        repeat(16) {
            val encoded = StorageBlobCompressionV1.encodeIfSmaller(sample, minInputBytes = 512)
            val decoded = StorageBlobCompressionV1.decode(encoded, maxOutputBytes = 8192, expectedLength = sample.size)
            check(decoded.size == sample.size)
        }
    }
}
