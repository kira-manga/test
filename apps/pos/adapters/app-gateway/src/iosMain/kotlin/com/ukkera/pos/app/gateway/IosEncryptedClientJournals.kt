package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalActionApprovalPhase
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.catalog.store.LocalPurchasingDocumentProfileV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SelfOwnedIosNativeProfileV1
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

private const val IOS_LEGACY_INTENT_MANIFEST_FILE = "ios-client-intents.manifest.enc"
private const val IOS_LEGACY_INTENT_OWNER_MARKER_FILE = "ios-client-intents.legacy-owner.enc"
private const val IOS_LEGACY_INTENT_ARCHIVE_PREFIX = "ios-client-intent-archive-"
private const val IOS_LEGACY_INTENT_SEGMENT_PREFIX = "ios-client-intent-seg-"
private const val IOS_SCOPED_MANIFEST_FILE = "manifest.enc"
private const val IOS_SCOPED_ARCHIVE_PREFIX = "archive-"
private const val IOS_SCOPED_SEGMENT_PREFIX = ClientArchiveSegmentCodecV2.SEGMENT_PREFIX
private const val IOS_READ_VIEW_MANIFEST_FILE = "read-views.v1.enc"
private const val IOS_READ_VIEW_MANIFEST_FORMAT = "ukkera.ios.client-read-views/v1"
private const val IOS_INTENT_ARCHIVE_SUFFIX = ".enc"
private const val IOS_INTENT_SEGMENT_SUFFIX = ClientArchiveSegmentCodecV2.SEGMENT_SUFFIX
private const val IOS_LEGACY_CREDENTIAL_MANIFEST_FILE = "ios-client-credentials.manifest.enc"
private const val IOS_LEGACY_CREDENTIAL_OWNER_MARKER_FILE = "ios-client-credentials.legacy-owner.enc"
private const val IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES = 4 * 1024
private const val IOS_ENVELOPE_OVERHEAD_BYTES = SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
private const val IOS_INTENT_MANIFEST_MAX_FILE_BYTES = MAX_CLIENT_INTENT_MANIFEST_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES
private const val IOS_INTENT_ENTRY_MAX_FILE_BYTES = MAX_CLIENT_ENTRY_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES
private const val IOS_INTENT_SEGMENT_MAX_FILE_BYTES =
    ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES
private const val IOS_READ_VIEW_MAX_FILE_BYTES = MAX_CLIENT_READ_VIEW_BYTES_V1 + IOS_ENVELOPE_OVERHEAD_BYTES
private const val IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES = MAX_CLIENT_CREDENTIAL_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES
private const val IOS_LEGACY_OWNER_MARKER_MAX_FILE_BYTES = IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES

private enum class IosJournalStorageLocation { PER_OWNER_SCOPE, LEGACY_ROOT }

internal fun iosIntentJournalScope(owner: LocalClientIdentity): String {
    val digest = sha256(
        "ukkera.ios.client-intent-owner/v1|${owner.scope.canonicalKey()}|${owner.deviceId.value}|${owner.actorId.value}"
            .encodeToByteArray(),
    ).value
    return "intent-${digest.take(32)}"
}

/**
 * Isolated per-owner, per-journal directory scope for disposable encrypted iOS read views.
 * Uses the admitted `intent-<32hex>` prefix with a distinct domain-separated hash so read views
 * never share a directory or filename namespace with durable intent manifests or archives.
 */
internal fun iosReadViewJournalScope(owner: LocalClientIdentity, journalId: DomainId): String {
    val digest = sha256(
        "ukkera.ios.client-read-views-owner/v1|${owner.scope.canonicalKey()}|${owner.deviceId.value}|${owner.actorId.value}|${journalId.value}"
            .encodeToByteArray(),
    ).value
    return "intent-${digest.take(32)}"
}

internal fun iosCredentialJournalScope(owner: LocalClientDeviceIdentity): String {
    val digest = sha256(
        "ukkera.ios.client-credential-owner/v1|${owner.scope.canonicalKey()}|${owner.deviceId.value}"
            .encodeToByteArray(),
    ).value
    return "cred-${digest.take(32)}"
}

internal interface IosJournalNamespaceAccess {
    fun assertContinuity()
    fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray?
    fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int)
    fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int)
    fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String>
    fun deleteJournalFileIfPresent(journalScope: String, name: String)
    fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray?
    fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int)
    fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int)
    fun listLegacyRootJournalFileNames(prefix: String = ""): List<String>
    fun deleteLegacyRootJournalFileIfPresent(name: String)
}

private fun IosSelfOwnedOriginalNamespace.asJournalNamespaceAccess(): IosJournalNamespaceAccess =
    object : IosJournalNamespaceAccess {
        override fun assertContinuity() = this@asJournalNamespaceAccess.assertContinuity()
        override fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
            this@asJournalNamespaceAccess.readJournalFile(journalScope, name, maximumBytes)
        override fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalNamespaceAccess.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
        override fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalNamespaceAccess.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
        override fun listJournalFileNames(journalScope: String, prefix: String): List<String> =
            this@asJournalNamespaceAccess.listJournalFileNames(journalScope, prefix)
        override fun deleteJournalFileIfPresent(journalScope: String, name: String) =
            this@asJournalNamespaceAccess.deleteJournalFileIfPresent(journalScope, name)
        override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
            this@asJournalNamespaceAccess.readLegacyRootJournalFile(name, maximumBytes)
        override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalNamespaceAccess.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
        override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalNamespaceAccess.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
        override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
            this@asJournalNamespaceAccess.listLegacyRootJournalFileNames(prefix)
        override fun deleteLegacyRootJournalFileIfPresent(name: String) =
            this@asJournalNamespaceAccess.deleteLegacyRootJournalFileIfPresent(name)
    }

/**
 * Genuine iPhone/iPad encrypted client pending-intent journal backed by
 * [IosSelfOwnedOriginalNamespace] (private Application Support container, `O_NOFOLLOW`,
 * backup-excluded, `NSFileProtectionCompleteUntilFirstUserAuthentication`, `fsync` + readback +
 * atomic rename + dir `fsync`) and [IosSelfOwnedStorageKey] (iOS Data Protection Keychain
 * `WhenUnlockedThisDeviceOnly` AES-256-GCM via CryptoKit) (E3-031 / #251, #438, #439).
 *
 * Each actor/device/branch owner uses an isolated per-owner directory under the admitted slot
 * (`journals/intent-<sha256-32hex>/`) for both its manifest and archives (#439), while preserving
 * read/reopen compatibility with any existing owner-bound legacy slot-root journal. Plaintext,
 * AES-GCM envelope, and filesystem limits agree exactly (#438).
 *
 * [openExisting] refuses a missing manifest instead of silently creating an empty journal;
 * [createNew] requires an absent manifest for this owner. Acknowledgement durably writes and
 * verifies the exclusive archive record BEFORE removing the active pending entry.
 */
public class IosEncryptedClientIntentJournal private constructor(
    owner: LocalClientIdentity,
    private val namespace: IosJournalNamespaceAccess,
    private val storageKey: IosSelfOwnedStorageKey,
    private val journalId: DomainId,
    internal val isSimulatorFixture: Boolean,
    private val storageLocation: IosJournalStorageLocation,
) : LocalClientIntentJournal(owner) {
    internal val ownerScope: String = iosIntentJournalScope(owner)
    internal val readViewScope: String = iosReadViewJournalScope(owner, journalId)
    private val ioMutex: Mutex = Mutex()
    private var closed: Boolean = false
    private var verifiedCensus: IosVerifiedArchiveCensus? = null
    private val readViewsStore: IosEncryptedClientReadViewStore = IosEncryptedClientReadViewStore()
    override internal val readViews: LocalClientReadViewStore get() = readViewsStore

    /**
     * Disposable encrypted iOS read-view store enabling [LocalWorkflowReadViewCoordinator]
     * (`pos.changes.snapshot-batch` and `pos.changes.pull`) on iPhone/iPad.
     *
     * Uses an isolated per-owner scope directory ([readViewScope]) and domain-separated AEAD
     * bound to `(owner, journalId, storageKey.keyId)`. Never carries write authority and never
     * touches the durable intent manifest or archive files.
     */
    private inner class IosEncryptedClientReadViewStore : LocalClientReadViewStore(this@IosEncryptedClientIntentJournal.owner) {
        private val gate = Mutex()
        private var storeClosed = false
        private var hasCached = false
        private var cachedBatch: StoredClientReadViewBatchV1? = null
        private var repairAttempted = false

        private fun readViewAad(): ByteArray =
            "ukkera.ios.client-read-views/v1|batch|${owner.scope.canonicalKey()}|${owner.actorId.value}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}"
                .encodeToByteArray()

        private fun encodeManifest(batch: StoredClientReadViewBatchV1?): ByteArray {
            batch?.validate(owner)
            val manifest = IosClientReadViewManifestV1(
                format = IOS_READ_VIEW_MANIFEST_FORMAT,
                owner = owner,
                journalId = journalId,
                keyId = storageKey.keyId,
                batch = batch,
            )
            val bytes = journalJson.encodeToString(IosClientReadViewManifestV1.serializer(), manifest)
                .encodeToByteArray(throwOnInvalidSequence = true)
            if (bytes.size !in 1..MAX_CLIENT_READ_VIEW_BYTES_V1) {
                bytes.fill(0)
                error("ios.client.read-views.capacity")
            }
            return bytes
        }

        private fun decodeManifest(plain: ByteArray): StoredClientReadViewBatchV1? {
            check(plain.size in 1..MAX_CLIENT_READ_VIEW_BYTES_V1)
            val manifest = journalJson.decodeFromString(
                IosClientReadViewManifestV1.serializer(),
                plain.decodeToString(throwOnInvalidSequence = true),
            )
            check(
                manifest.format == IOS_READ_VIEW_MANIFEST_FORMAT &&
                    manifest.owner == owner &&
                    manifest.journalId == journalId &&
                    manifest.keyId == storageKey.keyId,
            )
            manifest.batch?.validate(owner)
            encodeManifest(manifest.batch).useWiped { check(it.contentEquals(plain)) }
            return manifest.batch
        }

        private fun copyBatch(batch: StoredClientReadViewBatchV1?): StoredClientReadViewBatchV1? =
            batch?.copy(pages = batch.pages.toList())

        private fun clearCache() {
            hasCached = false
            cachedBatch = null
        }

        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> =
            withContext(Dispatchers.IO) {
                gate.withLock {
                    if (closed || storeClosed) return@withLock JournalRead.Unavailable
                    try {
                        namespace.assertContinuity()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        clearCache()
                        return@withLock JournalRead.Unavailable
                    }
                    if (hasCached) {
                        return@withLock JournalRead.Value(copyBatch(cachedBatch))
                    }
                    try {
                        val sealed = namespace.readJournalFile(
                            readViewScope,
                            IOS_READ_VIEW_MANIFEST_FILE,
                            IOS_READ_VIEW_MAX_FILE_BYTES,
                        )
                        val loaded = if (sealed == null) {
                            null
                        } else {
                            storageKey.openJournal(sealed, readViewAad(), MAX_CLIENT_READ_VIEW_BYTES_V1)
                                .useWiped(::decodeManifest)
                        }
                        namespace.assertContinuity()
                        if (closed || storeClosed) return@withLock JournalRead.Unavailable
                        cachedBatch = copyBatch(loaded)
                        hasCached = true
                        JournalRead.Value(loaded)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        clearCache()
                        // Disposable read-view cache corruption: reset at most once while
                        // namespace continuity remains verified; durable intents are untouched.
                        if (repairAttempted || closed || storeClosed) {
                            storeClosed = true
                            return@withLock JournalRead.Unavailable
                        }
                        repairAttempted = true
                        try {
                            namespace.assertContinuity()
                            namespace.deleteJournalFileIfPresent(readViewScope, IOS_READ_VIEW_MANIFEST_FILE)
                            namespace.assertContinuity()
                            cachedBatch = null
                            hasCached = true
                            JournalRead.Value(null)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            storeClosed = true
                            JournalRead.Unavailable
                        }
                    }
                }
            }

        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
            val captured = try {
                copyBatch(batch).also { it?.validate(owner) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return JournalWrite.UNAVAILABLE
            }
            return withContext(Dispatchers.IO) {
                gate.withLock {
                    if (closed || storeClosed) return@withLock JournalWrite.UNAVAILABLE
                    try {
                        namespace.assertContinuity()
                        if (hasCached && cachedBatch == captured) {
                            return@withLock JournalWrite.DURABLE
                        }
                        encodeManifest(captured).useWiped { plain ->
                            val sealed = storageKey.sealJournal(plain, readViewAad(), MAX_CLIENT_READ_VIEW_BYTES_V1)
                            namespace.replaceJournalFileAtomic(
                                readViewScope,
                                IOS_READ_VIEW_MANIFEST_FILE,
                                sealed,
                                IOS_READ_VIEW_MAX_FILE_BYTES,
                            )
                        }
                        namespace.assertContinuity()
                        if (closed || storeClosed) return@withLock JournalWrite.UNAVAILABLE
                        cachedBatch = copyBatch(captured)
                        hasCached = true
                        JournalWrite.DURABLE
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        clearCache()
                        storeClosed = true
                        JournalWrite.UNAVAILABLE
                    }
                }
            }
        }

        override suspend fun close() {
            withContext(NonCancellable + Dispatchers.IO) {
                gate.withLock {
                    storeClosed = true
                    clearCache()
                }
            }
        }
    }

    private data class IosVerifiedArchiveCensus(
        val manifestDigest: String,
        val archivedCount: Long,
        val sealedSegmentCount: Long,
        val sealedArchivedCount: Long,
        val sealedHeadDigest: String?,
        val prunedSegmentFloor: Long,
        val prunedArchivedCount: Long,
        val prunedHeadDigest: String?,
        val sourceRecords: List<StoredClientDocumentarySourceV1>,
        val looseArchiveNames: List<String>,
        val looseArchiveNameSet: Set<String>,
        val segmentNames: List<String>,
        val sealedArchiveIndex: HashMap<OperationId, String>,
    )

    private suspend inline fun <T> withIoLock(crossinline block: () -> T): T =
        withContext(Dispatchers.IO) { ioMutex.withLock { block() } }

    override internal suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> =
        withIoLock {
            runJournalRead {
                val state = readState(operationId)
                state.manifest.entries.singleOrNull { it.operationId == operationId } ?: state.selectedArchive
            }
        }

    override internal suspend fun pending(): JournalRead<List<StoredClientIntentV1>> =
        withIoLock {
            runJournalRead { readState().manifest.entries.sortedBy { it.operationId.value } }
        }

    override internal suspend fun documentarySource(documentId: DomainId): JournalRead<StoredClientDocumentarySourceV1?> =
        withIoLock {
            runJournalRead { readState().manifest.sourceRecords.singleOrNull { it.documentId == documentId } }
        }

    override internal suspend fun documentarySources(): JournalRead<List<StoredClientDocumentarySourceV1>> =
        withIoLock {
            runJournalRead { readState().manifest.sourceRecords.sortedBy { it.documentId.value } }
        }

    override internal suspend fun saveDocumentarySource(source: StoredClientDocumentarySourceV1): JournalWrite =
        withIoLock {
            runJournalWrite {
                val bytes = encodeSource(source)
                bytes.useWiped {
                    val captured = decodeSource(it)
                    val operations = captured.operationIds.toSet()
                    val state = readState(checkOperations = operations)
                    val existing = state.manifest.sourceRecords.singleOrNull { s -> s.documentId == captured.documentId }
                    when {
                        existing != null -> if (existing == captured) JournalWrite.DURABLE else JournalWrite.IDENTITY_CONFLICT
                        captured.completionAttemptCount != 1 -> JournalWrite.IDENTITY_CONFLICT
                        state.operationConflict || state.manifest.sourceRecords.any { retained ->
                            retained.operationIds.any { id -> id in operations }
                        } -> JournalWrite.IDENTITY_CONFLICT
                        state.manifest.sourceRecords.size >= MAX_CLIENT_DOCUMENTARY_SOURCES -> JournalWrite.NO_CAPACITY
                        else -> {
                            writeManifest(state.manifest.withSource(captured))
                            JournalWrite.DURABLE
                        }
                    }
                }
            }
        }

    override internal suspend fun appendDocumentaryCompletionRetry(source: StoredClientDocumentarySourceV1): JournalWrite =
        withIoLock {
            runJournalWrite {
                val bytes = encodeSource(source)
                bytes.useWiped {
                    val captured = decodeSource(it)
                    val previousId = captured.priorCompletionOperationIds.lastOrNull()
                    val newOperationId = captured.latestCompleteOperationId
                    val state = readState(previousId, setOf(newOperationId))
                    val existing = state.manifest.sourceRecords.singleOrNull { s -> s.documentId == captured.documentId }
                    when {
                        existing == null || captured.completionAttemptCount == 1 -> JournalWrite.IDENTITY_CONFLICT
                        existing == captured -> JournalWrite.DURABLE
                        !captured.isOneCompletionAppendOf(existing) -> JournalWrite.IDENTITY_CONFLICT
                        existing.completionAttemptCount >= MAX_CLIENT_DOCUMENTARY_COMPLETION_ATTEMPTS -> JournalWrite.NO_CAPACITY
                        state.operationConflict || state.manifest.sourceRecords.any { s -> newOperationId in s.operationIds } ->
                            JournalWrite.IDENTITY_CONFLICT
                        state.manifest.entries.any { e -> e.operationId != existing.latestCompleteOperationId } ->
                            JournalWrite.UNAVAILABLE
                        else -> {
                            val previous = state.manifest.entries.singleOrNull { e -> e.operationId == existing.latestCompleteOperationId }
                                ?: state.selectedArchive ?: return@useWiped JournalWrite.UNAVAILABLE
                            if (!existing.hasClosedStaleCompletion(previous)) return@useWiped JournalWrite.UNAVAILABLE
                            writeManifest(state.manifest.replaceSource(captured))
                            JournalWrite.DURABLE
                        }
                    }
                }
            }
        }

    override internal suspend fun stage(intent: StoredClientIntentV1): JournalWrite =
        withIoLock {
            runJournalWrite {
                encodeEntry(intent).useWiped { bytes ->
                    val captured = decodeEntry(bytes)
                    check(captured.localPhase == LocalPendingPhase.STAGED && !captured.acknowledged)
                    val state = readState(captured.operationId)
                    val existing = state.manifest.entries.singleOrNull { it.operationId == captured.operationId }
                        ?: state.selectedArchive
                    val source = state.manifest.sourceFor(captured.operationId)
                    when {
                        source != null && !source.accepts(captured) -> JournalWrite.IDENTITY_CONFLICT
                        captured.iosDocumentaryCommand() && source == null -> JournalWrite.IDENTITY_CONFLICT
                        existing != null -> if (existing.sameIntent(captured)) JournalWrite.DURABLE else JournalWrite.IDENTITY_CONFLICT
                        state.manifest.entries.size >= MAX_CLIENT_PENDING -> JournalWrite.NO_CAPACITY
                        else -> {
                            writeManifest(state.manifest.next(state.manifest.entries + captured))
                            JournalWrite.DURABLE
                        }
                    }
                }
            }
        }

    override internal suspend fun markDispatched(operationId: OperationId): JournalWrite =
        withIoLock {
            runJournalWrite {
                val state = readState(operationId)
                val entry = state.manifest.entries.singleOrNull { it.operationId == operationId }
                    ?: state.selectedArchive ?: error("client.intent.required")
                if (entry.iosDocumentaryCommand() && state.manifest.sourceFor(operationId) == null)
                    return@runJournalWrite JournalWrite.UNAVAILABLE
                if (entry.actionApproval != null && entry.actionApproval.localPhase != LocalActionApprovalPhase.ATTACHED)
                    return@runJournalWrite JournalWrite.UNAVAILABLE
                if (entry.localPhase == LocalPendingPhase.STAGED) {
                    writeManifest(state.manifest.replace(entry.copy(phase = LocalPendingPhase.DISPATCH_UNRESOLVED.name)))
                }
                JournalWrite.DURABLE
            }
        }

    override internal suspend fun updateActionApproval(
        previous: StoredClientIntentV1,
        next: StoredClientIntentV1,
    ): JournalWrite = withIoLock {
        runJournalWrite {
            val prevBytes = encodeEntry(previous)
            try {
                encodeEntry(next).useWiped { nextBytes ->
                    val before = decodeEntry(prevBytes)
                    val after = decodeEntry(nextBytes)
                    if (!validClientActionApprovalTransition(before, after)) return@useWiped JournalWrite.IDENTITY_CONFLICT
                    val current = readState(before.operationId).manifest
                    val retained = current.entries.singleOrNull { it.operationId == before.operationId }
                        ?: return@useWiped JournalWrite.IDENTITY_CONFLICT
                    when {
                        retained == after -> JournalWrite.DURABLE
                        retained != before -> JournalWrite.IDENTITY_CONFLICT
                        else -> {
                            writeManifest(current.replace(after))
                            JournalWrite.DURABLE
                        }
                    }
                }
            } finally {
                prevBytes.fill(0)
            }
        }
    }

    override internal suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite =
        withIoLock {
            runJournalWrite {
                encodeResult(result).useWiped { bytes ->
                    val captured = decodeResult(bytes)
                    if (captured.operationId != operationId || captured.originalActorId != owner.actorId)
                        return@useWiped JournalWrite.IDENTITY_CONFLICT
                    val state = readState(operationId)
                    val entry = state.manifest.entries.singleOrNull { it.operationId == operationId }
                        ?: state.selectedArchive ?: error("client.intent.required")
                    when {
                        entry.recorded != null && entry.recorded != captured -> JournalWrite.IDENTITY_CONFLICT
                        entry.recorded != null -> JournalWrite.DURABLE
                        else -> {
                            writeManifest(state.manifest.replace(entry.copy(
                                phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name,
                                recorded = captured,
                            )))
                            JournalWrite.DURABLE
                        }
                    }
                }
            }
        }

    override internal suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite =
        withIoLock {
            runJournalWrite {
                encodeResult(result).useWiped { bytes ->
                    val captured = decodeResult(bytes)
                    if (captured.operationId != operationId || captured.originalActorId != owner.actorId)
                        return@useWiped JournalWrite.IDENTITY_CONFLICT
                    val state = readState(operationId)
                    val active = state.manifest.entries.singleOrNull { it.operationId == operationId }
                    val archived = state.selectedArchive
                    if (active == null) {
                        return@useWiped if (archived != null && archived.recorded == captured && archived.acknowledged)
                            JournalWrite.DURABLE else JournalWrite.IDENTITY_CONFLICT
                    }
                    if (active.recorded != captured || active.acknowledged) return@useWiped JournalWrite.IDENTITY_CONFLICT
                    val retained = active.copy(acknowledged = true)
                    val previousCensus = verifiedCensus
                    if (archived != null) {
                        check(archived == retained)
                    } else {
                        encodeEntry(retained).useWiped { plain ->
                            val sealed = storageKey.sealJournal(plain, archiveAad(operationId), MAX_CLIENT_ENTRY_BYTES)
                            createExclusiveArchive(operationId, sealed)
                        }
                    }
                    check(state.manifest.archivedCount < Long.MAX_VALUE) { "client.archive.count_overflow" }
                    val nextManifest = state.manifest.next(
                        entries = state.manifest.entries.filterNot { it.operationId == operationId },
                        archivedCount = state.manifest.archivedCount + 1L,
                    )
                    val nextDigest = writeManifest(nextManifest)
                    if (archived == null && previousCensus != null &&
                        previousCensus.sourceRecords == nextManifest.sourceRecords &&
                        nextManifest.sourceFor(operationId) == null
                    ) {
                        val addedName = archiveFilename(operationId)
                        val updatedLoose = (previousCensus.looseArchiveNames + addedName).sorted()
                        verifiedCensus = previousCensus.copy(
                            manifestDigest = nextDigest,
                            archivedCount = nextManifest.archivedCount,
                            looseArchiveNames = updatedLoose,
                            looseArchiveNameSet = updatedLoose.toHashSet(),
                        )
                    } else {
                        verifiedCensus = null
                    }
                    maybeCompactLooseArchives(nextManifest)
                    JournalWrite.DURABLE
                }
            }
        }

    /**
     * Safely prunes sealed archive segments strictly older than [cutoff] while preserving the
     * continuous SHA-256 hash chain anchor ([IosClientIntentManifestV1.prunedSegmentFloor],
     * [IosClientIntentManifestV1.prunedHeadDigest]) and retaining at least
     * [minimumRetainedSegments] newest sealed segments (#730 / Decision #6).
     */
    public suspend fun pruneArchivedSegmentsOlderThan(
        cutoff: com.ukkera.pos.types.UtcInstant,
        minimumRetainedSegments: Int = 1,
    ): com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1 {
        require(minimumRetainedSegments >= 1) { "At least one tail segment must be retained" }
        return withIoLock {
            if (closed) return@withIoLock com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Unavailable
            try {
                namespace.assertContinuity()
                val manifest = readState().manifest
                val committedSegmentCount = manifest.sealedSegmentCountOrZero
                val currentFloor = manifest.prunedSegmentFloorOrZero
                val retainedSegments = committedSegmentCount - currentFloor
                if (retainedSegments <= minimumRetainedSegments.toLong()) {
                    return@withIoLock com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.NothingEligible
                }
                val maxCandidateIndex = committedSegmentCount - minimumRetainedSegments.toLong()
                val documentaryOps = manifest.sourceRecords.flatMapTo(HashSet()) { it.operationIds }
                val activeOps = manifest.entries.mapTo(HashSet()) { it.operationId }

                var newFloor = currentFloor
                var newPrunedHeadDigest = manifest.prunedHeadDigest
                var prunedOpsCount = 0L
                var reclaimedBytes = 0L
                val toDelete = mutableListOf<String>()

                for (segIndex in (currentFloor + 1L)..maxCandidateIndex) {
                    val segName = segmentFilename(segIndex)
                    val sealed = readSegmentBytes(segName)
                        ?: error("iOS client intent segment missing during prune")
                    val segDigest = sha256(sealed).value
                    var allEligible = true
                    var segOpsCount = 0L
                    storageKey.openJournal(sealed, segmentAad(segName), ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
                        val parsed = ClientArchiveSegmentCodecV2.readIndex(plain, expectedSegmentIndex = segIndex)
                        check(parsed.previousSegmentDigest == newPrunedHeadDigest)
                        segOpsCount = parsed.operationIds.size.toLong()
                        for (opId in parsed.operationIds) {
                            if (opId in activeOps || opId in documentaryOps) {
                                allEligible = false
                                break
                            }
                            val entryBytes = ClientArchiveSegmentCodecV2.extractEntry(plain, opId, segIndex)
                                ?: error("iOS client intent segment missing indexed operation")
                            val entry = entryBytes.useWiped(::decodeEntry)
                            check(entry.operationId == opId && entry.acknowledged)
                            if (entry.iosDocumentaryCommand()) {
                                allEligible = false
                                break
                            }
                            val recorded = entry.recorded
                            if (recorded == null || recorded.recordedAt >= cutoff) {
                                allEligible = false
                                break
                            }
                        }
                    }
                    if (!allEligible) break
                    newFloor = segIndex
                    newPrunedHeadDigest = segDigest
                    prunedOpsCount += segOpsCount
                    reclaimedBytes += sealed.size.toLong()
                    toDelete += segName
                }

                if (toDelete.isEmpty()) {
                    return@withIoLock com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.NothingEligible
                }

                val updatedManifest = manifest.withPrunedSegments(
                    prunedFloor = newFloor,
                    addedPrunedCount = prunedOpsCount,
                    prunedDigest = checkNotNull(newPrunedHeadDigest),
                )
                // Commit manifest floor/digest atomically BEFORE deleting pruned segment files.
                writeManifest(updatedManifest)
                for (segName in toDelete) {
                    deleteArchiveFile(segName)
                }
                verifiedCensus = null
                com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Pruned(
                    prunedSegmentCount = toDelete.size.toLong(),
                    prunedOperationCount = prunedOpsCount,
                    reclaimedBytes = reclaimedBytes,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                verifiedCensus = null
                com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Unavailable
            }
        }
    }

    override internal fun clientArchivePrunerOrNull(): com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner =
        com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner { cutoff, minimumRetainedSegments ->
            pruneArchivedSegmentsOlderThan(cutoff, minimumRetainedSegments)
        }

    override public suspend fun close() {
        withContext(NonCancellable + Dispatchers.IO) {
            ioMutex.withLock { closed = true }
            readViewsStore.close()
        }
    }

    override fun toString(): String = "IosEncryptedClientIntentJournalV1([REDACTED])"

    private inline fun <T> runJournalRead(block: () -> T): JournalRead<T> {
        if (closed) return JournalRead.Unavailable
        return try {
            namespace.assertContinuity()
            JournalRead.Value(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            JournalRead.Unavailable
        }
    }

    private inline fun runJournalWrite(block: () -> JournalWrite): JournalWrite {
        if (closed) return JournalWrite.UNAVAILABLE
        return try {
            namespace.assertContinuity()
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            JournalWrite.UNAVAILABLE
        }
    }

    private data class ReadState(
        val manifest: IosClientIntentManifestV1,
        val selectedArchive: StoredClientIntentV1?,
        val operationConflict: Boolean,
    )

    private fun readState(selectedId: OperationId? = null, checkOperations: Set<OperationId> = emptySet()): ReadState {
        val sealedManifest = readManifestBytes()
            ?: error("iOS client intent manifest missing")
        val manifestDigest = sha256(sealedManifest).value
        val manifest = storageKey.openJournal(sealedManifest, manifestAad(), MAX_CLIENT_INTENT_MANIFEST_BYTES).useWiped { bytes ->
            journalJson.decodeFromString(
                IosClientIntentManifestV1.serializer(),
                bytes.decodeToString(throwOnInvalidSequence = true),
            ).also { decoded ->
                decoded.validate(owner, journalId, storageKey.keyId)
                encodeManifest(decoded).useWiped { check(it.contentEquals(bytes)) }
            }
        }
        val archiveFiles = listArchiveNames()
        val segmentFiles = listSegmentNames()
        val census = verifiedCensus
        if (census != null &&
            census.manifestDigest == manifestDigest &&
            census.archivedCount == manifest.archivedCount &&
            census.sealedSegmentCount == manifest.sealedSegmentCountOrZero &&
            census.sealedArchivedCount == manifest.sealedArchivedCountOrZero &&
            census.sealedHeadDigest == manifest.sealedHeadDigest &&
            census.prunedSegmentFloor == manifest.prunedSegmentFloorOrZero &&
            census.prunedArchivedCount == manifest.prunedArchivedCountOrZero &&
            census.prunedHeadDigest == manifest.prunedHeadDigest &&
            census.sourceRecords == manifest.sourceRecords &&
            census.looseArchiveNames == archiveFiles &&
            census.segmentNames == segmentFiles &&
            manifest.entries.none { archiveFilename(it.operationId) in census.looseArchiveNameSet || it.operationId in census.sealedArchiveIndex }
        ) {
            var selected: StoredClientIntentV1? = null
            if (selectedId != null) {
                selected = readArchiveFromCensus(selectedId, census, manifest)
            }
            var operationConflict = manifest.entries.any { it.operationId in checkOperations }
            for (opId in checkOperations) {
                if (archiveFilename(opId) in census.looseArchiveNameSet || opId in census.sealedArchiveIndex) {
                    check(readArchiveFromCensus(opId, census, manifest) != null)
                    operationConflict = true
                }
            }
            return ReadState(manifest, selected, operationConflict)
        }

        verifiedCensus = null
        var selected: StoredClientIntentV1? = null
        var duplicates = 0L
        var operationConflict = manifest.entries.any { it.operationId in checkOperations }
        val activeById = manifest.entries.associateBy { it.operationId }
        val requiredCompletions = buildMap<OperationId, StoredClientDocumentarySourceV1> {
            manifest.sourceRecords.forEach { source -> source.priorCompletionOperationIds.forEach { put(it, source) } }
        }
        val observedCompletions = mutableSetOf<OperationId>()
        manifest.entries.forEach { entry ->
            requiredCompletions[entry.operationId]?.let { source ->
                check(source.hasClosedStaleCompletion(entry))
                observedCompletions += entry.operationId
            }
        }
        val archivePrefix = archivePrefix()
        val looseIds = HashMap<OperationId, StoredClientIntentV1>(archiveFiles.size * 2 + 1)
        var looseCount = 0L
        for (name in archiveFiles) {
            check(name.endsWith(IOS_INTENT_ARCHIVE_SUFFIX))
            val rawOp = name.removePrefix(archivePrefix).removeSuffix(IOS_INTENT_ARCHIVE_SUFFIX)
            val operationId = OperationId(rawOp)
            val sealed = readArchiveBytes(name)
                ?: error("iOS client intent archive missing during scan")
            val entry = storageKey.openJournal(sealed, archiveAad(operationId), MAX_CLIENT_ENTRY_BYTES).useWiped(::decodeEntry)
            check(entry.operationId == operationId && entry.acknowledged && entry.recorded != null)
            val source = manifest.sourceFor(operationId)
            check(!entry.iosDocumentaryCommand() || source != null)
            source?.let { check(it.accepts(entry)) }
            requiredCompletions[operationId]?.let { retained ->
                check(retained.hasClosedStaleCompletion(entry))
                observedCompletions += operationId
            }
            if (operationId in checkOperations) operationConflict = true
            val active = activeById[operationId]
            if (active != null) {
                check(active.recorded != null && !active.acknowledged && entry == active.copy(acknowledged = true))
                duplicates += 1L
            }
            if (operationId == selectedId) {
                check(selected == null)
                selected = entry
            }
            check(looseIds.put(operationId, entry) == null)
            looseCount += 1L
        }
        val parsedSegments = segmentFiles.map { segName ->
            val segIndex = parseSegmentIndex(segName)
                ?: error("Invalid iOS client intent segment filename")
            segIndex to segName
        }.sortedBy { it.first }
        val committedSegmentCount = manifest.sealedSegmentCountOrZero
        val prunedFloor = manifest.prunedSegmentFloorOrZero
        val stalePrunedSegments = parsedSegments.filter { it.first <= prunedFloor }
        val activeSegments = parsedSegments.filter { it.first > prunedFloor }
        val expectedActiveCount = committedSegmentCount - prunedFloor
        val hasExtraCandidate = activeSegments.size.toLong() == expectedActiveCount + 1L
        check(activeSegments.size.toLong() == expectedActiveCount || hasExtraCandidate)
        val committedEnd = expectedActiveCount.toInt()
        val newSealedIndex = HashMap<OperationId, String>(committedEnd.coerceAtLeast(1) * ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT)
        val staleCompactedLoose = HashSet<OperationId>()
        var expectedPrevDigest: String? = manifest.prunedHeadDigest
        for (i in 0 until committedEnd) {
            val (segIndex, segName) = activeSegments[i]
            check(segIndex == prunedFloor + (i + 1).toLong())
            val isLatestCommitted = segIndex == committedSegmentCount
            val sealed = readSegmentBytes(segName)
                ?: error("iOS client intent segment missing during scan")
            val segDigest = sha256(sealed).value
            storageKey.openJournal(sealed, segmentAad(segName), ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
                val index = ClientArchiveSegmentCodecV2.readIndex(plain, expectedSegmentIndex = segIndex)
                check(index.previousSegmentDigest == expectedPrevDigest)
                for (opId in index.operationIds) {
                    check(opId !in activeById && manifest.sourceFor(opId) == null)
                    val matchingLoose = looseIds[opId]
                    if (matchingLoose != null) {
                        // Tolerate crash after manifest commit (Step 2) before loose cleanup (Step 3)
                        // ONLY for the latest committed segment and ONLY when the loose file matches identically.
                        check(isLatestCommitted)
                        val extracted = ClientArchiveSegmentCodecV2.extractEntry(plain, opId, segIndex)
                            ?: error("iOS client intent segment missing indexed operation")
                        extracted.useWiped { entryBytes ->
                            val decoded = decodeEntry(entryBytes)
                            check(decoded == matchingLoose)
                        }
                        staleCompactedLoose += opId
                    }
                    check(newSealedIndex.put(opId, segName) == null)
                    if (opId in checkOperations) operationConflict = true
                    if (opId == selectedId && matchingLoose == null) {
                        check(selected == null)
                        val extracted = ClientArchiveSegmentCodecV2.extractEntry(plain, opId, segIndex)
                            ?: error("iOS client intent segment missing indexed operation")
                        selected = extracted.useWiped { entryBytes ->
                            val decoded = decodeEntry(entryBytes)
                            check(decoded.operationId == opId && decoded.acknowledged && decoded.recorded != null)
                            decoded
                        }
                    }
                }
            }
            expectedPrevDigest = segDigest
        }
        check(newSealedIndex.size.toLong() + manifest.prunedArchivedCountOrZero == manifest.sealedArchivedCountOrZero)
        check(expectedPrevDigest == manifest.sealedHeadDigest)
        var effectiveSegmentFiles = segmentFiles
        if (stalePrunedSegments.isNotEmpty()) {
            val stalePrunedNames = stalePrunedSegments.mapTo(HashSet()) { it.second }
            for (staleName in stalePrunedNames) {
                deleteArchiveFile(staleName)
            }
            effectiveSegmentFiles = effectiveSegmentFiles.filterNot { it in stalePrunedNames }
        }
        if (hasExtraCandidate) {
            // Tolerate crash after segment creation (Step 1) before manifest update (Step 2)
            // ONLY when the extra segment is at exact next index, chains from manifest.sealedHeadDigest,
            // authenticates under AEAD, and every entry is still intact as a matching loose file.
            check(staleCompactedLoose.isEmpty())
            val (extraIndex, extraName) = activeSegments[committedEnd]
            check(extraIndex == committedSegmentCount + 1L)
            val sealed = readSegmentBytes(extraName)
                ?: error("iOS client intent segment missing during scan")
            storageKey.openJournal(sealed, segmentAad(extraName), ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
                val index = ClientArchiveSegmentCodecV2.readIndex(plain, expectedSegmentIndex = extraIndex)
                check(index.previousSegmentDigest == manifest.sealedHeadDigest)
                check(index.operationIds.isNotEmpty())
                for (opId in index.operationIds) {
                    val matchingLoose = looseIds[opId] ?: error("iOS uncommitted segment missing loose archive")
                    check(opId !in activeById && opId !in newSealedIndex && manifest.sourceFor(opId) == null)
                    val extracted = ClientArchiveSegmentCodecV2.extractEntry(plain, opId, extraIndex)
                        ?: error("iOS client intent segment missing indexed operation")
                    extracted.useWiped { entryBytes ->
                        val decoded = decodeEntry(entryBytes)
                        check(decoded == matchingLoose)
                    }
                }
            }
            deleteArchiveFile(extraName)
            effectiveSegmentFiles = effectiveSegmentFiles.filterNot { it == extraName }
        }
        val effectiveLooseCount = looseCount - staleCompactedLoose.size.toLong()
        check(effectiveLooseCount + newSealedIndex.size.toLong() + manifest.prunedArchivedCountOrZero == manifest.archivedCount + duplicates)
        var effectiveArchiveFiles = archiveFiles
        if (staleCompactedLoose.isNotEmpty()) {
            val staleFileNames = staleCompactedLoose.mapTo(HashSet()) { archiveFilename(it) }
            for (staleName in staleFileNames) {
                deleteArchiveFile(staleName)
            }
            effectiveArchiveFiles = archiveFiles.filterNot { it in staleFileNames }
        }
        check(observedCompletions == requiredCompletions.keys)
        if (duplicates == 0L) {
            verifiedCensus = IosVerifiedArchiveCensus(
                manifestDigest = manifestDigest,
                archivedCount = manifest.archivedCount,
                sealedSegmentCount = manifest.sealedSegmentCountOrZero,
                sealedArchivedCount = manifest.sealedArchivedCountOrZero,
                sealedHeadDigest = manifest.sealedHeadDigest,
                prunedSegmentFloor = manifest.prunedSegmentFloorOrZero,
                prunedArchivedCount = manifest.prunedArchivedCountOrZero,
                prunedHeadDigest = manifest.prunedHeadDigest,
                sourceRecords = manifest.sourceRecords,
                looseArchiveNames = effectiveArchiveFiles,
                looseArchiveNameSet = effectiveArchiveFiles.toHashSet(),
                segmentNames = effectiveSegmentFiles,
                sealedArchiveIndex = newSealedIndex,
            )
        }
        return ReadState(manifest, selected, operationConflict)
    }

    private fun readArchiveFromCensus(
        operationId: OperationId,
        census: IosVerifiedArchiveCensus,
        manifest: IosClientIntentManifestV1,
    ): StoredClientIntentV1? {
        val looseName = archiveFilename(operationId)
        if (looseName in census.looseArchiveNameSet) {
            val sealed = readArchiveBytes(looseName)
                ?: error("iOS client intent archive missing during census lookup")
            val entry = storageKey.openJournal(sealed, archiveAad(operationId), MAX_CLIENT_ENTRY_BYTES).useWiped(::decodeEntry)
            check(entry.operationId == operationId && entry.acknowledged && entry.recorded != null)
            val source = manifest.sourceFor(operationId)
            check(!entry.iosDocumentaryCommand() || source != null)
            source?.let { check(it.accepts(entry)) }
            return entry
        }
        val segName = census.sealedArchiveIndex[operationId] ?: return null
        val segIndex = parseSegmentIndex(segName) ?: error("Invalid iOS client intent segment filename")
        val sealed = readSegmentBytes(segName)
            ?: error("iOS client intent segment missing during census lookup")
        return storageKey.openJournal(sealed, segmentAad(segName), ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
            val extracted = ClientArchiveSegmentCodecV2.extractEntry(plain, operationId, segIndex)
                ?: error("iOS client intent segment missing indexed operation")
            extracted.useWiped { entryBytes ->
                val entry = decodeEntry(entryBytes)
                check(entry.operationId == operationId && entry.acknowledged && entry.recorded != null)
                check(!entry.iosDocumentaryCommand() && manifest.sourceFor(operationId) == null)
                entry
            }
        }
    }

    private fun maybeCompactLooseArchives(manifest: IosClientIntentManifestV1) {
        val documentaryOps = manifest.sourceRecords.flatMapTo(HashSet()) { it.operationIds }
        val activeOps = manifest.entries.mapTo(HashSet()) { it.operationId }
        val archivePrefix = archivePrefix()
        val archiveFiles = verifiedCensus?.looseArchiveNames ?: listArchiveNames()
        val candidates = ArrayList<Pair<OperationId, String>>()
        for (name in archiveFiles) {
            if (!name.endsWith(IOS_INTENT_ARCHIVE_SUFFIX)) continue
            val opId = OperationId(name.removePrefix(archivePrefix).removeSuffix(IOS_INTENT_ARCHIVE_SUFFIX))
            if (opId !in documentaryOps && opId !in activeOps) {
                candidates += opId to name
            }
        }
        if (candidates.size < ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) return
        candidates.sortBy { it.first.value }
        val nextSegmentIndex = manifest.sealedSegmentCountOrZero + 1L
        val headerBaseBytes = 4 + 8 + 1 + (if (manifest.sealedHeadDigest != null) 32 else 0) + 4
        val batch = ArrayList<Pair<OperationId, ByteArray>>(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT)
        val batchFileNames = ArrayList<String>(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT)
        var runningBytes = headerBaseBytes
        try {
            for ((opId, fileName) in candidates) {
                if (batch.size >= ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) break
                val sealed = readArchiveBytes(fileName)
                    ?: error("iOS client intent archive missing during compaction")
                val plainBytes = storageKey.openJournal(sealed, archiveAad(opId), MAX_CLIENT_ENTRY_BYTES)
                val entry = try {
                    decodeEntry(plainBytes).also { decoded ->
                        check(decoded.operationId == opId && decoded.acknowledged && decoded.recorded != null)
                    }
                } catch (failure: Throwable) {
                    plainBytes.fill(0)
                    throw failure
                }
                if (entry.iosDocumentaryCommand()) {
                    plainBytes.fill(0)
                    continue
                }
                val addedBytes = 44 + plainBytes.size
                if (runningBytes + addedBytes > ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES) {
                    plainBytes.fill(0)
                    break
                }
                batch += opId to plainBytes
                batchFileNames += fileName
                runningBytes += addedBytes
            }
            if (batch.isEmpty()) return
            val segName = segmentFilename(nextSegmentIndex)
            val segDigest = ClientArchiveSegmentCodecV2.encode(nextSegmentIndex, manifest.sealedHeadDigest, batch).useWiped { plain ->
                val sealed = storageKey.sealJournal(plain, segmentAad(segName), ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES)
                createExclusiveSegment(segName, sealed)
                sha256(sealed).value
            }
            val prev = verifiedCensus
            val updatedManifest = manifest.withSealedSegment(nextSegmentIndex, batch.size.toLong(), segDigest)
            val updatedDigest = writeManifest(updatedManifest)
            for (fileName in batchFileNames) {
                deleteArchiveFile(fileName)
            }
            if (prev != null) {
                val removedSet = batchFileNames.toHashSet()
                val remainingLoose = prev.looseArchiveNames.filterNot { it in removedSet }
                val updatedSegs = (prev.segmentNames + segName).sorted()
                val updatedIndex = HashMap(prev.sealedArchiveIndex)
                for ((opId, _) in batch) updatedIndex[opId] = segName
                verifiedCensus = IosVerifiedArchiveCensus(
                    manifestDigest = updatedDigest,
                    archivedCount = updatedManifest.archivedCount,
                    sealedSegmentCount = updatedManifest.sealedSegmentCountOrZero,
                    sealedArchivedCount = updatedManifest.sealedArchivedCountOrZero,
                    sealedHeadDigest = updatedManifest.sealedHeadDigest,
                    prunedSegmentFloor = updatedManifest.prunedSegmentFloorOrZero,
                    prunedArchivedCount = updatedManifest.prunedArchivedCountOrZero,
                    prunedHeadDigest = updatedManifest.prunedHeadDigest,
                    sourceRecords = updatedManifest.sourceRecords,
                    looseArchiveNames = remainingLoose,
                    looseArchiveNameSet = remainingLoose.toHashSet(),
                    segmentNames = updatedSegs,
                    sealedArchiveIndex = updatedIndex,
                )
            }
        } finally {
            batch.forEach { it.second.fill(0) }
        }
    }

    private fun writeManifest(manifest: IosClientIntentManifestV1): String {
        val previousCensus = verifiedCensus
        return encodeManifest(manifest).useWiped { plain ->
            val sealed = storageKey.sealJournal(plain, manifestAad(), MAX_CLIENT_INTENT_MANIFEST_BYTES)
            replaceManifestBytes(sealed)
            val newDigest = sha256(sealed).value
            verifiedCensus = if (previousCensus != null &&
                previousCensus.archivedCount == manifest.archivedCount &&
                previousCensus.sealedSegmentCount == manifest.sealedSegmentCountOrZero &&
                previousCensus.sealedArchivedCount == manifest.sealedArchivedCountOrZero &&
                previousCensus.sealedHeadDigest == manifest.sealedHeadDigest &&
                previousCensus.prunedSegmentFloor == manifest.prunedSegmentFloorOrZero &&
                previousCensus.prunedArchivedCount == manifest.prunedArchivedCountOrZero &&
                previousCensus.prunedHeadDigest == manifest.prunedHeadDigest &&
                previousCensus.sourceRecords == manifest.sourceRecords
            ) {
                previousCensus.copy(manifestDigest = newDigest)
            } else null
            newDigest
        }
    }

    private fun readManifestBytes(): ByteArray? = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.readJournalFile(ownerScope, IOS_SCOPED_MANIFEST_FILE, IOS_INTENT_MANIFEST_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.readLegacyRootJournalFile(IOS_LEGACY_INTENT_MANIFEST_FILE, IOS_INTENT_MANIFEST_MAX_FILE_BYTES)
    }

    private fun replaceManifestBytes(sealed: ByteArray) = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.replaceJournalFileAtomic(ownerScope, IOS_SCOPED_MANIFEST_FILE, sealed, IOS_INTENT_MANIFEST_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.replaceLegacyRootJournalFileAtomic(IOS_LEGACY_INTENT_MANIFEST_FILE, sealed, IOS_INTENT_MANIFEST_MAX_FILE_BYTES)
    }

    private fun createExclusiveArchive(operationId: OperationId, sealed: ByteArray) = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.createExclusiveJournalFile(ownerScope, archiveFilename(operationId), sealed, IOS_INTENT_ENTRY_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.createExclusiveLegacyRootJournalFile(archiveFilename(operationId), sealed, IOS_INTENT_ENTRY_MAX_FILE_BYTES)
    }

    private fun createExclusiveSegment(segName: String, sealed: ByteArray) = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.createExclusiveJournalFile(ownerScope, segName, sealed, IOS_INTENT_SEGMENT_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.createExclusiveLegacyRootJournalFile(segName, sealed, IOS_INTENT_SEGMENT_MAX_FILE_BYTES)
    }

    private fun deleteArchiveFile(name: String) = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.deleteJournalFileIfPresent(ownerScope, name)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.deleteLegacyRootJournalFileIfPresent(name)
    }

    private fun readArchiveBytes(name: String): ByteArray? = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.readJournalFile(ownerScope, name, IOS_INTENT_ENTRY_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.readLegacyRootJournalFile(name, IOS_INTENT_ENTRY_MAX_FILE_BYTES)
    }

    private fun readSegmentBytes(name: String): ByteArray? = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.readJournalFile(ownerScope, name, IOS_INTENT_SEGMENT_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.readLegacyRootJournalFile(name, IOS_INTENT_SEGMENT_MAX_FILE_BYTES)
    }

    private fun listArchiveNames(): List<String> = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.listJournalFileNames(ownerScope, IOS_SCOPED_ARCHIVE_PREFIX)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.listLegacyRootJournalFileNames(IOS_LEGACY_INTENT_ARCHIVE_PREFIX)
    }

    private fun listSegmentNames(): List<String> = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.listJournalFileNames(ownerScope, IOS_SCOPED_SEGMENT_PREFIX)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.listLegacyRootJournalFileNames(IOS_LEGACY_INTENT_SEGMENT_PREFIX)
    }

    private fun archivePrefix(): String = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE -> IOS_SCOPED_ARCHIVE_PREFIX
        IosJournalStorageLocation.LEGACY_ROOT -> IOS_LEGACY_INTENT_ARCHIVE_PREFIX
    }

    private fun segmentPrefix(): String = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE -> IOS_SCOPED_SEGMENT_PREFIX
        IosJournalStorageLocation.LEGACY_ROOT -> IOS_LEGACY_INTENT_SEGMENT_PREFIX
    }

    private fun segmentFilename(index: Long): String {
        check(index >= 1L)
        return "${segmentPrefix()}${index.toString(16).padStart(16, '0')}$IOS_INTENT_SEGMENT_SUFFIX"
    }

    private fun parseSegmentIndex(name: String): Long? {
        val prefix = segmentPrefix()
        if (name.length != prefix.length + 16 + IOS_INTENT_SEGMENT_SUFFIX.length) return null
        if (!name.startsWith(prefix) || !name.endsWith(IOS_INTENT_SEGMENT_SUFFIX)) return null
        val hex = name.substring(prefix.length, prefix.length + 16)
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' }) return null
        return hex.toLongOrNull(16)?.takeIf { it >= 1L }
    }

    private fun manifestAad(): ByteArray =
        "ukkera.ios.client-intents/v1|manifest|${owner.scope.canonicalKey()}|${owner.actorId.value}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}"
            .encodeToByteArray()

    private fun archiveAad(operationId: OperationId): ByteArray =
        "ukkera.ios.client-intents/v1|archive|${owner.scope.canonicalKey()}|${owner.actorId.value}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}|${operationId.value}"
            .encodeToByteArray()

    private fun segmentAad(segmentName: String): ByteArray =
        "ukkera.ios.client-intents/v1|archive-segment|${owner.scope.canonicalKey()}|${owner.actorId.value}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}|$segmentName"
            .encodeToByteArray()

    private fun archiveFilename(operationId: OperationId): String =
        "${archivePrefix()}${operationId.value}$IOS_INTENT_ARCHIVE_SUFFIX"

    private fun encodeManifest(manifest: IosClientIntentManifestV1): ByteArray {
        manifest.validate(owner, journalId, storageKey.keyId)
        val bytes = journalJson.encodeToString(IosClientIntentManifestV1.serializer(), manifest)
            .encodeToByteArray(throwOnInvalidSequence = true)
        try { check(bytes.size in 1..MAX_CLIENT_INTENT_MANIFEST_BYTES); return bytes }
        catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    private fun encodeEntry(entry: StoredClientIntentV1): ByteArray {
        entry.validate(owner)
        val bytes = journalJson.encodeToString(StoredClientIntentV1.serializer(), entry)
            .encodeToByteArray(throwOnInvalidSequence = true)
        try { check(bytes.size in 1..MAX_CLIENT_ENTRY_BYTES); return bytes }
        catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    private fun decodeEntry(bytes: ByteArray): StoredClientIntentV1 {
        check(bytes.size in 1..MAX_CLIENT_ENTRY_BYTES)
        val entry = journalJson.decodeFromString(
            StoredClientIntentV1.serializer(),
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        entry.validate(owner)
        encodeEntry(entry).useWiped { check(it.contentEquals(bytes)) }
        return entry
    }

    private fun encodeResult(result: StoredKernelResultV1): ByteArray {
        result.validate()
        val bytes = journalJson.encodeToString(StoredKernelResultV1.serializer(), result)
            .encodeToByteArray(throwOnInvalidSequence = true)
        try { check(bytes.size in 1..MAX_CLIENT_ENTRY_BYTES); return bytes }
        catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    private fun decodeResult(bytes: ByteArray): StoredKernelResultV1 {
        check(bytes.size in 1..MAX_CLIENT_ENTRY_BYTES)
        val result = journalJson.decodeFromString(
            StoredKernelResultV1.serializer(),
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        encodeResult(result).useWiped { check(it.contentEquals(bytes)) }
        return result
    }

    private fun encodeSource(source: StoredClientDocumentarySourceV1): ByteArray {
        source.validate(owner)
        val bytes = journalJson.encodeToString(StoredClientDocumentarySourceV1.serializer(), source)
            .encodeToByteArray(throwOnInvalidSequence = true)
        try { check(bytes.size in 1..MAX_CLIENT_DOCUMENTARY_SOURCE_BYTES); return bytes }
        catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    private fun decodeSource(bytes: ByteArray): StoredClientDocumentarySourceV1 {
        check(bytes.size in 1..MAX_CLIENT_DOCUMENTARY_SOURCE_BYTES)
        val source = journalJson.decodeFromString(
            StoredClientDocumentarySourceV1.serializer(),
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        source.validate(owner)
        encodeSource(source).useWiped { check(it.contentEquals(bytes)) }
        return source
    }

    public companion object {
        /** Enrolls one brand-new encrypted iOS client intent journal; refuses if already present. */
        public fun createNew(
            owner: LocalClientIdentity,
            namespace: IosSelfOwnedOriginalNamespace,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
        ): IosEncryptedClientIntentJournal =
            createNewInternal(
                owner = owner,
                namespace = namespace.asJournalNamespaceAccess(),
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = false,
            )

        /** Opens and completely verifies one existing encrypted iOS client intent journal; fails closed if missing. */
        public fun openExisting(
            owner: LocalClientIdentity,
            namespace: IosSelfOwnedOriginalNamespace,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
        ): IosEncryptedClientIntentJournal =
            openExistingInternal(
                owner = owner,
                namespace = namespace.asJournalNamespaceAccess(),
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = false,
            )

        /** Simulator-test-only fixture creation; never accepted by production composition APIs (#462). */
        internal fun createNewForSimulatorFixture(
            owner: LocalClientIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
        ): IosEncryptedClientIntentJournal =
            createNewInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = true,
            )

        /** Internal creation from a verified [IosJournalNamespaceAccess] wrapper. */
        internal fun createNewFromAccess(
            owner: LocalClientIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientIntentJournal =
            createNewInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
            )

        /** Simulator-test-only fixture reopen; never accepted by production composition APIs (#462). */
        internal fun openExistingForSimulatorFixture(
            owner: LocalClientIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
        ): IosEncryptedClientIntentJournal =
            openExistingInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = true,
            )

        /** Internal reopen from a verified [IosJournalNamespaceAccess] wrapper. */
        internal fun openExistingFromAccess(
            owner: LocalClientIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientIntentJournal =
            openExistingInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
            )

        private fun createNewInternal(
            owner: LocalClientIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientIntentJournal {
            namespace.assertContinuity()
            val ownerScope = iosIntentJournalScope(owner)
            check(namespace.readJournalFile(ownerScope, IOS_SCOPED_MANIFEST_FILE, IOS_INTENT_MANIFEST_MAX_FILE_BYTES) == null) {
                "iOS client intent journal already exists for this owner"
            }
            check(namespace.listJournalFileNames(ownerScope, IOS_SCOPED_ARCHIVE_PREFIX).isEmpty()) {
                "iOS client intent archive remnants exist before creation for this owner"
            }
            check(namespace.listJournalFileNames(ownerScope, IOS_SCOPED_SEGMENT_PREFIX).isEmpty()) {
                "iOS client intent archive segment remnants exist before creation for this owner"
            }
            // Preserve existing owner-bound legacy slot-root journals (#439): never treat failed
            // AES-GCM authentication as proof of a different owner. Allow coexisting per-owner
            // enrollment on a slot that holds a legacy root journal ONLY when an authenticated
            // legacy-owner marker positively proves a different owner owns the legacy root.
            val legacyPresent = namespace.readLegacyRootJournalFile(
                IOS_LEGACY_INTENT_MANIFEST_FILE,
                IOS_INTENT_MANIFEST_MAX_FILE_BYTES,
            ) != null ||
                namespace.listLegacyRootJournalFileNames(IOS_LEGACY_INTENT_ARCHIVE_PREFIX).isNotEmpty() ||
                namespace.listLegacyRootJournalFileNames(IOS_LEGACY_INTENT_SEGMENT_PREFIX).isNotEmpty()
            if (legacyPresent) {
                val verifiedLegacyOwner = readLegacyIntentOwnerMarker(owner.scope, owner.deviceId, namespace, storageKey)
                    ?: error(
                        "Legacy iOS client intent journal exists on slot root without verified ownership; " +
                            "reopen the legacy owner before creating another journal",
                    )
                check(verifiedLegacyOwner.owner != owner) {
                    "iOS client intent journal already exists in legacy slot root for this owner"
                }
            }
            val journal = IosEncryptedClientIntentJournal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
                storageLocation = IosJournalStorageLocation.PER_OWNER_SCOPE,
            )
            val empty = IosClientIntentManifestV1(
                owner = owner,
                journalId = journalId,
                keyId = storageKey.keyId,
                revision = 0L,
                archivedCount = 0L,
                entries = emptyList(),
            )
            journal.writeManifest(empty)
            journal.readState()
            return journal
        }

        private fun openExistingInternal(
            owner: LocalClientIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientIntentJournal {
            namespace.assertContinuity()
            val ownerScope = iosIntentJournalScope(owner)
            val legacyMarker = readLegacyIntentOwnerMarker(owner.scope, owner.deviceId, namespace, storageKey)
            val location = when {
                legacyMarker != null && legacyMarker.owner == owner -> {
                    check(legacyMarker.journalId == journalId) {
                        "Legacy iOS client intent journal owner marker mismatch on journalId"
                    }
                    check(
                        namespace.readLegacyRootJournalFile(
                            IOS_LEGACY_INTENT_MANIFEST_FILE,
                            IOS_INTENT_MANIFEST_MAX_FILE_BYTES,
                        ) != null,
                    ) { "Legacy iOS client intent manifest missing" }
                    IosJournalStorageLocation.LEGACY_ROOT
                }
                namespace.readJournalFile(ownerScope, IOS_SCOPED_MANIFEST_FILE, IOS_INTENT_MANIFEST_MAX_FILE_BYTES) != null ->
                    IosJournalStorageLocation.PER_OWNER_SCOPE
                legacyMarker == null && namespace.readLegacyRootJournalFile(
                    IOS_LEGACY_INTENT_MANIFEST_FILE,
                    IOS_INTENT_MANIFEST_MAX_FILE_BYTES,
                ) != null -> IosJournalStorageLocation.LEGACY_ROOT
                else -> error("iOS client intent manifest missing")
            }
            val journal = IosEncryptedClientIntentJournal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
                storageLocation = location,
            )
            journal.readState()
            if (location == IosJournalStorageLocation.LEGACY_ROOT && legacyMarker == null) {
                writeLegacyIntentOwnerMarker(owner, journalId, namespace, storageKey)
            }
            return journal
        }

        private fun legacyIntentOwnerMarkerAad(scope: BranchScope, deviceId: DomainId, keyId: DomainId): ByteArray =
            "ukkera.ios.client-intents/v1|legacy-owner|${scope.canonicalKey()}|${deviceId.value}|${keyId.value}"
                .encodeToByteArray()

        private fun readLegacyIntentOwnerMarker(
            scope: BranchScope,
            deviceId: DomainId,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
        ): IosLegacyIntentOwnerMarkerV1? {
            val sealed = namespace.readLegacyRootJournalFile(
                IOS_LEGACY_INTENT_OWNER_MARKER_FILE,
                IOS_LEGACY_OWNER_MARKER_MAX_FILE_BYTES,
            ) ?: return null
            val aad = legacyIntentOwnerMarkerAad(scope, deviceId, storageKey.keyId)
            return storageKey.openJournal(sealed, aad, IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES).useWiped { plain ->
                val marker = journalJson.decodeFromString(
                    IosLegacyIntentOwnerMarkerV1.serializer(),
                    plain.decodeToString(throwOnInvalidSequence = true),
                )
                marker.validate(scope, deviceId, storageKey.keyId)
                marker
            }
        }

        private fun writeLegacyIntentOwnerMarker(
            owner: LocalClientIdentity,
            journalId: DomainId,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
        ) {
            val marker = IosLegacyIntentOwnerMarkerV1(owner = owner, journalId = journalId, keyId = storageKey.keyId)
            marker.validate(owner.scope, owner.deviceId, storageKey.keyId)
            val plain = journalJson.encodeToString(IosLegacyIntentOwnerMarkerV1.serializer(), marker)
                .encodeToByteArray(throwOnInvalidSequence = true)
            plain.useWiped { bytes ->
                check(bytes.size in 1..IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES)
                val sealed = storageKey.sealJournal(
                    bytes,
                    legacyIntentOwnerMarkerAad(owner.scope, owner.deviceId, storageKey.keyId),
                    IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES,
                )
                namespace.replaceLegacyRootJournalFileAtomic(
                    IOS_LEGACY_INTENT_OWNER_MARKER_FILE,
                    sealed,
                    IOS_LEGACY_OWNER_MARKER_MAX_FILE_BYTES,
                )
            }
        }
    }
}

@Serializable
private data class IosClientReadViewManifestV1(
    val format: String,
    val owner: LocalClientIdentity,
    val journalId: DomainId,
    val keyId: DomainId,
    val batch: StoredClientReadViewBatchV1?,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
private data class IosLegacyIntentOwnerMarkerV1(
    @EncodeDefault val profile: String = "ukkera.ios.client-intents.legacy-owner/v1",
    val owner: LocalClientIdentity,
    val journalId: DomainId,
    val keyId: DomainId,
) {
    fun validate(scope: BranchScope, deviceId: DomainId, expectedKeyId: DomainId) {
        check(profile == "ukkera.ios.client-intents.legacy-owner/v1")
        check(owner.scope == scope && owner.deviceId == deviceId && keyId == expectedKeyId)
    }
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
private data class IosClientIntentManifestV1(
    val profile: String = "ukkera.ios.client-intents/v1",
    val owner: LocalClientIdentity,
    val journalId: DomainId,
    val keyId: DomainId,
    val revision: Long,
    val archivedCount: Long,
    val entries: List<StoredClientIntentV1>,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val documentarySources: List<StoredClientDocumentarySourceV1>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val sealedSegmentCount: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val sealedArchivedCount: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val sealedHeadDigest: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val prunedSegmentFloor: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val prunedArchivedCount: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val prunedHeadDigest: String? = null,
) {
    val sourceRecords: List<StoredClientDocumentarySourceV1> get() = documentarySources.orEmpty()
    val sealedSegmentCountOrZero: Long get() = sealedSegmentCount ?: 0L
    val sealedArchivedCountOrZero: Long get() = sealedArchivedCount ?: 0L
    val prunedSegmentFloorOrZero: Long get() = prunedSegmentFloor ?: 0L
    val prunedArchivedCountOrZero: Long get() = prunedArchivedCount ?: 0L

    fun validate(expectedOwner: LocalClientIdentity, expectedJournalId: DomainId, expectedKeyId: DomainId) {
        check(profile == "ukkera.ios.client-intents/v1" && owner == expectedOwner &&
            journalId == expectedJournalId && keyId == expectedKeyId)
        check(revision >= 0L && archivedCount >= 0L &&
            entries.size <= MAX_CLIENT_PENDING && archivedCount <= Long.MAX_VALUE - entries.size)
        if (sealedSegmentCount == null) {
            check(sealedArchivedCount == null && sealedHeadDigest == null)
            check(prunedSegmentFloor == null && prunedArchivedCount == null && prunedHeadDigest == null)
        } else {
            check(sealedSegmentCount >= 1L)
            check(sealedArchivedCount != null && sealedArchivedCount in sealedSegmentCount..archivedCount)
            check(sealedHeadDigest != null && sealedHeadDigest.length == 64 &&
                sealedHeadDigest.all { it in '0'..'9' || it in 'a'..'f' })
            if (prunedSegmentFloor == null) {
                check(prunedArchivedCount == null && prunedHeadDigest == null)
            } else {
                check(prunedSegmentFloor in 1L..sealedSegmentCount)
                check(prunedArchivedCount != null && prunedArchivedCount in prunedSegmentFloor..sealedArchivedCount)
                check(prunedHeadDigest != null && prunedHeadDigest.length == 64 &&
                    prunedHeadDigest.all { it in '0'..'9' || it in 'a'..'f' })
                if (prunedSegmentFloor == sealedSegmentCount) {
                    check(prunedArchivedCount == sealedArchivedCount && prunedHeadDigest == sealedHeadDigest)
                }
            }
        }
        check(entries.map { it.operationId }.toSet().size == entries.size && entries.none { it.acknowledged })
        check(documentarySources == null || sourceRecords.size in 1..MAX_CLIENT_DOCUMENTARY_SOURCES)
        check(sourceRecords.map { it.documentId }.toSet().size == sourceRecords.size)
        val sourceOperations = sourceRecords.flatMap { it.operationIds }
        check(sourceOperations.toSet().size == sourceOperations.size)
        sourceRecords.forEach { it.validate(expectedOwner) }
        entries.forEach { entry ->
            entry.validate(expectedOwner)
            val source = sourceFor(entry.operationId)
            check(!entry.iosDocumentaryCommand() || source != null)
            source?.let { check(it.accepts(entry)) }
        }
    }

    fun next(entries: List<StoredClientIntentV1>, archivedCount: Long = this.archivedCount): IosClientIntentManifestV1 {
        check(revision < Long.MAX_VALUE)
        return copy(revision = revision + 1L, archivedCount = archivedCount, entries = entries)
    }

    fun withSealedSegment(segmentCount: Long, addedArchivedCount: Long, headDigest: String): IosClientIntentManifestV1 {
        check(revision < Long.MAX_VALUE && sealedArchivedCountOrZero <= Long.MAX_VALUE - addedArchivedCount)
        return copy(
            revision = revision + 1L,
            sealedSegmentCount = segmentCount,
            sealedArchivedCount = sealedArchivedCountOrZero + addedArchivedCount,
            sealedHeadDigest = headDigest,
        )
    }

    fun withPrunedSegments(prunedFloor: Long, addedPrunedCount: Long, prunedDigest: String): IosClientIntentManifestV1 {
        check(revision < Long.MAX_VALUE && prunedArchivedCountOrZero <= Long.MAX_VALUE - addedPrunedCount)
        return copy(
            revision = revision + 1L,
            prunedSegmentFloor = prunedFloor,
            prunedArchivedCount = prunedArchivedCountOrZero + addedPrunedCount,
            prunedHeadDigest = prunedDigest,
        )
    }

    fun replace(entry: StoredClientIntentV1): IosClientIntentManifestV1 {
        check(entries.count { it.operationId == entry.operationId } == 1)
        return next(entries.map { if (it.operationId == entry.operationId) entry else it })
    }

    fun sourceFor(operationId: OperationId): StoredClientDocumentarySourceV1? =
        sourceRecords.singleOrNull { operationId in it.operationIds }

    fun withSource(source: StoredClientDocumentarySourceV1): IosClientIntentManifestV1 {
        check(revision < Long.MAX_VALUE)
        return copy(revision = revision + 1L, documentarySources = sourceRecords + source)
    }

    fun replaceSource(source: StoredClientDocumentarySourceV1): IosClientIntentManifestV1 {
        check(revision < Long.MAX_VALUE)
        check(sourceRecords.count { it.documentId == source.documentId } == 1)
        return copy(
            revision = revision + 1L,
            documentarySources = sourceRecords.map { if (it.documentId == source.documentId) source else it },
        )
    }
}

private fun StoredClientIntentV1.iosDocumentaryCommand(): Boolean =
    commandVersion == 1 && commandName in setOf(
        LocalPurchasingDocumentProfileV1.BEGIN.name,
        LocalPurchasingDocumentProfileV1.CHUNK.name,
        LocalPurchasingDocumentProfileV1.COMPLETE.name,
    )

/**
 * Genuine iPhone/iPad encrypted client credential/revocation journal backed by
 * [IosSelfOwnedOriginalNamespace] + [IosSelfOwnedStorageKey] (E3-031 / #251).
 *
 * Uses a strict canonical binary wire format so opaque 52-byte access/refresh tokens are NEVER
 * turned into String/JSON/Base64. Storing revocation/recovery material never restores an
 * interactive login or grants Master authority.
 */
public class IosEncryptedClientCredentialJournal private constructor(
    owner: LocalClientDeviceIdentity,
    private val namespace: IosJournalNamespaceAccess,
    private val storageKey: IosSelfOwnedStorageKey,
    private val journalId: DomainId,
    internal val isSimulatorFixture: Boolean,
    private val storageLocation: IosJournalStorageLocation,
) : LocalClientCredentialJournal(owner) {
    internal val ownerScope: String = iosCredentialJournalScope(owner)
    private val ioMutex: Mutex = Mutex()
    private var closed: Boolean = false

    override internal suspend fun read(): JournalRead<StoredClientCredentials> {
        var snapshot: StoredClientCredentials? = null
        var handedOff = false
        try {
            val result = withContext(Dispatchers.IO) {
                ioMutex.withLock {
                    if (closed) return@withLock JournalRead.Unavailable
                    try {
                        namespace.assertContinuity()
                        JournalRead.Value(readState().also { snapshot = it })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "ios.client.credential_journal",
                            event = "read_failed",
                            error = failure,
                        )
                        JournalRead.Unavailable
                    }
                }
            }
            // Mark handed off only AFTER the cancellable IO-to-caller dispatch succeeds so
            // cancellation while resuming destroys decoded 52-byte OpaqueCredential tokens.
            handedOff = result is JournalRead.Value
            return result
        } finally {
            if (!handedOff) snapshot?.destroy()
        }
    }

    override internal suspend fun replace(
        expectedRevision: Long,
        next: StoredClientCredentials,
    ): JournalWrite = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (closed) return@withLock JournalWrite.UNAVAILABLE
            try {
                require(expectedRevision in 0L until Long.MAX_VALUE && next.revision == expectedRevision + 1L)
                namespace.assertContinuity()
                val encoded = encodeIosCredentials(next, owner, journalId, storageKey.keyId)
                try {
                    val verified = decodeIosCredentials(encoded, owner, journalId, storageKey.keyId)
                    try {
                        val actual = readState()
                        try {
                            if (actual.revision != expectedRevision) return@withLock JournalWrite.IDENTITY_CONFLICT
                            val sealed = storageKey.sealJournal(encoded, credentialAad(), MAX_CLIENT_CREDENTIAL_BYTES)
                            replaceManifestBytes(sealed)
                            JournalWrite.DURABLE
                        } finally {
                            actual.destroy()
                        }
                    } finally {
                        verified.destroy()
                    }
                } finally {
                    encoded.fill(0)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                JournalWrite.UNAVAILABLE
            }
        }
    }

    override public suspend fun close() {
        withContext(NonCancellable + Dispatchers.IO) {
            ioMutex.withLock { closed = true }
        }
    }

    override fun toString(): String = "IosEncryptedClientCredentialJournalV1([REDACTED])"

    private fun readState(): StoredClientCredentials {
        val sealed = readManifestBytes()
            ?: error("iOS client credential manifest missing")
        return storageKey.openJournal(sealed, credentialAad(), MAX_CLIENT_CREDENTIAL_BYTES).useWiped { plain ->
            decodeIosCredentials(plain, owner, journalId, storageKey.keyId)
        }
    }

    private fun readManifestBytes(): ByteArray? = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.readJournalFile(ownerScope, IOS_SCOPED_MANIFEST_FILE, IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.readLegacyRootJournalFile(IOS_LEGACY_CREDENTIAL_MANIFEST_FILE, IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES)
    }

    private fun replaceManifestBytes(sealed: ByteArray) = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.replaceJournalFileAtomic(ownerScope, IOS_SCOPED_MANIFEST_FILE, sealed, IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.replaceLegacyRootJournalFileAtomic(IOS_LEGACY_CREDENTIAL_MANIFEST_FILE, sealed, IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES)
    }

    private fun credentialAad(): ByteArray =
        "ukkera.ios.client-credentials/v1|manifest|${owner.scope.canonicalKey()}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}"
            .encodeToByteArray()

    public companion object {
        /** Enrolls one brand-new encrypted iOS client credential journal; refuses if already present. */
        public fun createNew(
            owner: LocalClientDeviceIdentity,
            namespace: IosSelfOwnedOriginalNamespace,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            formatVersion: Int = 3,
        ): IosEncryptedClientCredentialJournal =
            createNewInternal(
                owner = owner,
                namespace = namespace.asJournalNamespaceAccess(),
                storageKey = storageKey,
                journalId = journalId,
                formatVersion = formatVersion,
                isSimulatorFixture = false,
            )

        /** Opens and completely verifies one existing encrypted iOS client credential journal; fails closed if missing. */
        public fun openExisting(
            owner: LocalClientDeviceIdentity,
            namespace: IosSelfOwnedOriginalNamespace,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
        ): IosEncryptedClientCredentialJournal =
            openExistingInternal(
                owner = owner,
                namespace = namespace.asJournalNamespaceAccess(),
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = false,
            )

        /** Simulator-test-only fixture creation; never accepted by production composition APIs (#462). */
        internal fun createNewForSimulatorFixture(
            owner: LocalClientDeviceIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            formatVersion: Int = 3,
        ): IosEncryptedClientCredentialJournal =
            createNewInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                formatVersion = formatVersion,
                isSimulatorFixture = true,
            )

        /** Internal creation from a verified [IosJournalNamespaceAccess] wrapper. */
        internal fun createNewFromAccess(
            owner: LocalClientDeviceIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
            formatVersion: Int = 3,
        ): IosEncryptedClientCredentialJournal =
            createNewInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                formatVersion = formatVersion,
                isSimulatorFixture = isSimulatorFixture,
            )

        /** Simulator-test-only fixture reopen; never accepted by production composition APIs (#462). */
        internal fun openExistingForSimulatorFixture(
            owner: LocalClientDeviceIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
        ): IosEncryptedClientCredentialJournal =
            openExistingInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = true,
            )

        /** Internal reopen from a verified [IosJournalNamespaceAccess] wrapper. */
        internal fun openExistingFromAccess(
            owner: LocalClientDeviceIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientCredentialJournal =
            openExistingInternal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
            )

        private fun createNewInternal(
            owner: LocalClientDeviceIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            formatVersion: Int,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientCredentialJournal {
            require(formatVersion in 1..4)
            namespace.assertContinuity()
            val ownerScope = iosCredentialJournalScope(owner)
            check(namespace.readJournalFile(ownerScope, IOS_SCOPED_MANIFEST_FILE, IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES) == null) {
                "iOS client credential journal already exists for this owner"
            }
            val legacyCandidate = namespace.readLegacyRootJournalFile(
                IOS_LEGACY_CREDENTIAL_MANIFEST_FILE,
                IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES,
            )
            if (legacyCandidate != null) {
                val verifiedLegacyOwner = readLegacyCredentialOwnerMarker(owner.scope, namespace, storageKey)
                    ?: error(
                        "Legacy iOS client credential journal exists on slot root without verified ownership; " +
                            "reopen the legacy owner before creating another journal",
                    )
                check(verifiedLegacyOwner.toOwner() != owner) {
                    "iOS client credential journal already exists in legacy slot root for this owner"
                }
            }
            val journal = IosEncryptedClientCredentialJournal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
                storageLocation = IosJournalStorageLocation.PER_OWNER_SCOPE,
            )
            val initial = StoredClientCredentials(formatVersion = formatVersion)
            encodeIosCredentials(initial, owner, journalId, storageKey.keyId).useWiped { plain ->
                val sealed = storageKey.sealJournal(plain, journal.credentialAad(), MAX_CLIENT_CREDENTIAL_BYTES)
                journal.replaceManifestBytes(sealed)
            }
            journal.readState().destroy()
            return journal
        }

        private fun openExistingInternal(
            owner: LocalClientDeviceIdentity,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
            journalId: DomainId,
            isSimulatorFixture: Boolean,
        ): IosEncryptedClientCredentialJournal {
            namespace.assertContinuity()
            val ownerScope = iosCredentialJournalScope(owner)
            val legacyMarker = readLegacyCredentialOwnerMarker(owner.scope, namespace, storageKey)
            val location = when {
                legacyMarker != null && legacyMarker.toOwner() == owner -> {
                    check(legacyMarker.journalId == journalId) {
                        "Legacy iOS client credential journal owner marker mismatch on journalId"
                    }
                    check(
                        namespace.readLegacyRootJournalFile(
                            IOS_LEGACY_CREDENTIAL_MANIFEST_FILE,
                            IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES,
                        ) != null,
                    ) { "Legacy iOS client credential manifest missing" }
                    IosJournalStorageLocation.LEGACY_ROOT
                }
                namespace.readJournalFile(ownerScope, IOS_SCOPED_MANIFEST_FILE, IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES) != null ->
                    IosJournalStorageLocation.PER_OWNER_SCOPE
                legacyMarker == null && namespace.readLegacyRootJournalFile(
                    IOS_LEGACY_CREDENTIAL_MANIFEST_FILE,
                    IOS_CREDENTIAL_MANIFEST_MAX_FILE_BYTES,
                ) != null -> IosJournalStorageLocation.LEGACY_ROOT
                else -> error("iOS client credential manifest missing")
            }
            val journal = IosEncryptedClientCredentialJournal(
                owner = owner,
                namespace = namespace,
                storageKey = storageKey,
                journalId = journalId,
                isSimulatorFixture = isSimulatorFixture,
                storageLocation = location,
            )
            journal.readState().destroy()
            if (location == IosJournalStorageLocation.LEGACY_ROOT && legacyMarker == null) {
                writeLegacyCredentialOwnerMarker(owner, journalId, namespace, storageKey)
            }
            return journal
        }

        private fun legacyCredentialOwnerMarkerAad(scope: BranchScope, keyId: DomainId): ByteArray =
            "ukkera.ios.client-credentials/v1|legacy-owner|${scope.canonicalKey()}|${keyId.value}"
                .encodeToByteArray()

        private fun readLegacyCredentialOwnerMarker(
            scope: BranchScope,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
        ): IosLegacyCredentialOwnerMarkerV1? {
            val sealed = namespace.readLegacyRootJournalFile(
                IOS_LEGACY_CREDENTIAL_OWNER_MARKER_FILE,
                IOS_LEGACY_OWNER_MARKER_MAX_FILE_BYTES,
            ) ?: return null
            val aad = legacyCredentialOwnerMarkerAad(scope, storageKey.keyId)
            return storageKey.openJournal(sealed, aad, IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES).useWiped { plain ->
                val marker = journalJson.decodeFromString(
                    IosLegacyCredentialOwnerMarkerV1.serializer(),
                    plain.decodeToString(throwOnInvalidSequence = true),
                )
                marker.validate(scope, storageKey.keyId)
                marker
            }
        }

        private fun writeLegacyCredentialOwnerMarker(
            owner: LocalClientDeviceIdentity,
            journalId: DomainId,
            namespace: IosJournalNamespaceAccess,
            storageKey: IosSelfOwnedStorageKey,
        ) {
            val marker = IosLegacyCredentialOwnerMarkerV1(
                scope = owner.scope,
                deviceId = owner.deviceId,
                journalId = journalId,
                keyId = storageKey.keyId,
            )
            marker.validate(owner.scope, storageKey.keyId)
            val plain = journalJson.encodeToString(IosLegacyCredentialOwnerMarkerV1.serializer(), marker)
                .encodeToByteArray(throwOnInvalidSequence = true)
            plain.useWiped { bytes ->
                check(bytes.size in 1..IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES)
                val sealed = storageKey.sealJournal(
                    bytes,
                    legacyCredentialOwnerMarkerAad(owner.scope, storageKey.keyId),
                    IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES,
                )
                namespace.replaceLegacyRootJournalFileAtomic(
                    IOS_LEGACY_CREDENTIAL_OWNER_MARKER_FILE,
                    sealed,
                    IOS_LEGACY_OWNER_MARKER_MAX_FILE_BYTES,
                )
            }
        }
    }
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
private data class IosLegacyCredentialOwnerMarkerV1(
    @EncodeDefault val profile: String = "ukkera.ios.client-credentials.legacy-owner/v1",
    val scope: BranchScope,
    val deviceId: DomainId,
    val journalId: DomainId,
    val keyId: DomainId,
) {
    fun toOwner(): LocalClientDeviceIdentity = LocalClientDeviceIdentity(scope = scope, deviceId = deviceId)

    fun validate(expectedScope: BranchScope, expectedKeyId: DomainId) {
        check(profile == "ukkera.ios.client-credentials.legacy-owner/v1")
        check(scope == expectedScope && keyId == expectedKeyId)
    }
}

private fun encodeIosCredentials(
    state: StoredClientCredentials,
    owner: LocalClientDeviceIdentity,
    journalId: DomainId,
    keyId: DomainId,
): ByteArray = com.ukkera.pos.app.gateway.setup.ClientCredentialJournalCodec.encode(
    state = state,
    owner = owner,
    journalId = journalId,
    keyId = keyId,
    profile = com.ukkera.pos.app.gateway.setup.ClientCredentialJournalCodecProfile.IOS,
)

private fun decodeIosCredentials(
    bytes: ByteArray,
    owner: LocalClientDeviceIdentity,
    journalId: DomainId,
    keyId: DomainId,
): StoredClientCredentials = com.ukkera.pos.app.gateway.setup.ClientCredentialJournalCodec.decode(
    bytes = bytes,
    owner = owner,
    journalId = journalId,
    keyId = keyId,
    profile = com.ukkera.pos.app.gateway.setup.ClientCredentialJournalCodecProfile.IOS,
)

private fun com.ukkera.pos.security.BranchScope.canonicalKey(): String =
    "${organizationId.value}/${companyId.value}/${branchId.value}"
