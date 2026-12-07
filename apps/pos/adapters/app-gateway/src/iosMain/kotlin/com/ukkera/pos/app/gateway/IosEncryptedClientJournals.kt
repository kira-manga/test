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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

private const val IOS_LEGACY_INTENT_MANIFEST_FILE = "ios-client-intents.manifest.enc"
private const val IOS_LEGACY_INTENT_OWNER_MARKER_FILE = "ios-client-intents.legacy-owner.enc"
private const val IOS_LEGACY_INTENT_ARCHIVE_PREFIX = "ios-client-intent-archive-"
private const val IOS_SCOPED_MANIFEST_FILE = "manifest.enc"
private const val IOS_SCOPED_ARCHIVE_PREFIX = "archive-"
private const val IOS_INTENT_ARCHIVE_SUFFIX = ".enc"
private const val IOS_LEGACY_CREDENTIAL_MANIFEST_FILE = "ios-client-credentials.manifest.enc"
private const val IOS_LEGACY_CREDENTIAL_OWNER_MARKER_FILE = "ios-client-credentials.legacy-owner.enc"
private const val IOS_LEGACY_OWNER_MARKER_MAX_PLAIN_BYTES = 4 * 1024
private const val IOS_CLIENT_MAX_ARCHIVES_V1 = 4096
private const val IOS_ENVELOPE_OVERHEAD_BYTES = SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
private const val IOS_INTENT_MANIFEST_MAX_FILE_BYTES = MAX_CLIENT_INTENT_MANIFEST_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES
private const val IOS_INTENT_ENTRY_MAX_FILE_BYTES = MAX_CLIENT_ENTRY_BYTES + IOS_ENVELOPE_OVERHEAD_BYTES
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
    fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray?
    fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int)
    fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int)
    fun listLegacyRootJournalFileNames(prefix: String = ""): List<String>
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
        override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
            this@asJournalNamespaceAccess.readLegacyRootJournalFile(name, maximumBytes)
        override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalNamespaceAccess.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
        override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalNamespaceAccess.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
        override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
            this@asJournalNamespaceAccess.listLegacyRootJournalFileNames(prefix)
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
    private val ioMutex: Mutex = Mutex()
    private var closed: Boolean = false

    override internal suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> =
        ioMutex.withLock {
            runJournalRead {
                val state = readState(operationId)
                state.manifest.entries.singleOrNull { it.operationId == operationId } ?: state.selectedArchive
            }
        }

    override internal suspend fun pending(): JournalRead<List<StoredClientIntentV1>> =
        ioMutex.withLock {
            runJournalRead { readState().manifest.entries.sortedBy { it.operationId.value } }
        }

    override internal suspend fun documentarySource(documentId: DomainId): JournalRead<StoredClientDocumentarySourceV1?> =
        ioMutex.withLock {
            runJournalRead { readState().manifest.sourceRecords.singleOrNull { it.documentId == documentId } }
        }

    override internal suspend fun documentarySources(): JournalRead<List<StoredClientDocumentarySourceV1>> =
        ioMutex.withLock {
            runJournalRead { readState().manifest.sourceRecords.sortedBy { it.documentId.value } }
        }

    override internal suspend fun saveDocumentarySource(source: StoredClientDocumentarySourceV1): JournalWrite =
        ioMutex.withLock {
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
        ioMutex.withLock {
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
        ioMutex.withLock {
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
                        state.manifest.archivedCount + state.manifest.entries.size >= IOS_CLIENT_MAX_ARCHIVES_V1 ->
                            JournalWrite.NO_CAPACITY
                        else -> {
                            writeManifest(state.manifest.next(state.manifest.entries + captured))
                            JournalWrite.DURABLE
                        }
                    }
                }
            }
        }

    override internal suspend fun markDispatched(operationId: OperationId): JournalWrite =
        ioMutex.withLock {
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
    ): JournalWrite = ioMutex.withLock {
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
        ioMutex.withLock {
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
        ioMutex.withLock {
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
                    if (archived != null) {
                        check(archived == retained)
                    } else {
                        encodeEntry(retained).useWiped { plain ->
                            val sealed = storageKey.sealJournal(plain, archiveAad(operationId), MAX_CLIENT_ENTRY_BYTES)
                            createExclusiveArchive(operationId, sealed)
                        }
                    }
                    writeManifest(state.manifest.next(
                        entries = state.manifest.entries.filterNot { it.operationId == operationId },
                        archivedCount = state.manifest.archivedCount + 1L,
                    ))
                    JournalWrite.DURABLE
                }
            }
        }

    override public suspend fun close() {
        ioMutex.withLock { closed = true }
    }

    override fun toString(): String = "IosEncryptedClientIntentJournalV1([REDACTED])"

    private inline fun <T> runJournalRead(block: () -> T): JournalRead<T> {
        if (closed) return JournalRead.Unavailable
        return try {
            namespace.assertContinuity()
            JournalRead.Value(block())
        } catch (_: Throwable) {
            JournalRead.Unavailable
        }
    }

    private inline fun runJournalWrite(block: () -> JournalWrite): JournalWrite {
        if (closed) return JournalWrite.UNAVAILABLE
        return try {
            namespace.assertContinuity()
            block()
        } catch (_: Throwable) {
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
        val manifest = storageKey.openJournal(sealedManifest, manifestAad(), MAX_CLIENT_INTENT_MANIFEST_BYTES).useWiped { bytes ->
            journalJson.decodeFromString(
                IosClientIntentManifestV1.serializer(),
                bytes.decodeToString(throwOnInvalidSequence = true),
            ).also { decoded ->
                decoded.validate(owner, journalId, storageKey.keyId)
                encodeManifest(decoded).useWiped { check(it.contentEquals(bytes)) }
            }
        }
        var selected: StoredClientIntentV1? = null
        var duplicates = 0L
        var operationConflict = manifest.entries.any { it.operationId in checkOperations }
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
        val archiveFiles = listArchiveNames()
        var count = 0L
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
            val active = manifest.entries.singleOrNull { it.operationId == operationId }
            if (active != null) {
                check(active.recorded != null && !active.acknowledged && entry == active.copy(acknowledged = true))
                duplicates += 1L
            }
            if (operationId == selectedId) {
                check(selected == null)
                selected = entry
            }
            count += 1L
        }
        check(count == manifest.archivedCount + duplicates)
        check(observedCompletions == requiredCompletions.keys)
        return ReadState(manifest, selected, operationConflict)
    }

    private fun writeManifest(manifest: IosClientIntentManifestV1) {
        encodeManifest(manifest).useWiped { plain ->
            val sealed = storageKey.sealJournal(plain, manifestAad(), MAX_CLIENT_INTENT_MANIFEST_BYTES)
            replaceManifestBytes(sealed)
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

    private fun readArchiveBytes(name: String): ByteArray? = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.readJournalFile(ownerScope, name, IOS_INTENT_ENTRY_MAX_FILE_BYTES)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.readLegacyRootJournalFile(name, IOS_INTENT_ENTRY_MAX_FILE_BYTES)
    }

    private fun listArchiveNames(): List<String> = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE ->
            namespace.listJournalFileNames(ownerScope, IOS_SCOPED_ARCHIVE_PREFIX)
        IosJournalStorageLocation.LEGACY_ROOT ->
            namespace.listLegacyRootJournalFileNames(IOS_LEGACY_INTENT_ARCHIVE_PREFIX)
    }

    private fun archivePrefix(): String = when (storageLocation) {
        IosJournalStorageLocation.PER_OWNER_SCOPE -> IOS_SCOPED_ARCHIVE_PREFIX
        IosJournalStorageLocation.LEGACY_ROOT -> IOS_LEGACY_INTENT_ARCHIVE_PREFIX
    }

    private fun manifestAad(): ByteArray =
        "ukkera.ios.client-intents/v1|manifest|${owner.scope.canonicalKey()}|${owner.actorId.value}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}"
            .encodeToByteArray()

    private fun archiveAad(operationId: OperationId): ByteArray =
        "ukkera.ios.client-intents/v1|archive|${owner.scope.canonicalKey()}|${owner.actorId.value}|${owner.deviceId.value}|${journalId.value}|${storageKey.keyId.value}|${operationId.value}"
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
            // Preserve existing owner-bound legacy slot-root journals (#439): never treat failed
            // AES-GCM authentication as proof of a different owner. Allow coexisting per-owner
            // enrollment on a slot that holds a legacy root journal ONLY when an authenticated
            // legacy-owner marker positively proves a different owner owns the legacy root.
            val legacyPresent = namespace.readLegacyRootJournalFile(
                IOS_LEGACY_INTENT_MANIFEST_FILE,
                IOS_INTENT_MANIFEST_MAX_FILE_BYTES,
            ) != null || namespace.listLegacyRootJournalFileNames(IOS_LEGACY_INTENT_ARCHIVE_PREFIX).isNotEmpty()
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
) {
    val sourceRecords: List<StoredClientDocumentarySourceV1> get() = documentarySources.orEmpty()

    fun validate(expectedOwner: LocalClientIdentity, expectedJournalId: DomainId, expectedKeyId: DomainId) {
        check(profile == "ukkera.ios.client-intents/v1" && owner == expectedOwner &&
            journalId == expectedJournalId && keyId == expectedKeyId)
        check(revision >= 0L && archivedCount in 0L..IOS_CLIENT_MAX_ARCHIVES_V1.toLong() &&
            entries.size <= MAX_CLIENT_PENDING && archivedCount + entries.size <= IOS_CLIENT_MAX_ARCHIVES_V1)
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

    override internal suspend fun read(): JournalRead<StoredClientCredentials> = ioMutex.withLock {
        if (closed) return@withLock JournalRead.Unavailable
        try {
            namespace.assertContinuity()
            JournalRead.Value(readState())
        } catch (_: Throwable) {
            JournalRead.Unavailable
        }
    }

    override internal suspend fun replace(
        expectedRevision: Long,
        next: StoredClientCredentials,
    ): JournalWrite = ioMutex.withLock {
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
        } catch (_: Throwable) {
            JournalWrite.UNAVAILABLE
        }
    }

    override public suspend fun close() {
        ioMutex.withLock { closed = true }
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

private const val IOS_CREDENTIAL_FORMAT_V1 = 0x49434331 // "ICC1"
private const val IOS_CREDENTIAL_FORMAT_V2 = 0x49434332 // "ICC2"
private const val IOS_CREDENTIAL_FORMAT_V3 = 0x49434333 // "ICC3"
private const val IOS_CREDENTIAL_FORMAT_V4 = 0x49434334 // "ICC4"

private class IosBinaryWriter(private val maxBytes: Int) {
    private val buf = ByteArray(maxBytes)
    private var pos = 0

    fun putByte(v: Byte) { check(pos + 1 <= maxBytes); buf[pos++] = v }
    fun putInt(v: Int) {
        check(pos + 4 <= maxBytes)
        buf[pos++] = ((v ushr 24) and 0xff).toByte()
        buf[pos++] = ((v ushr 16) and 0xff).toByte()
        buf[pos++] = ((v ushr 8) and 0xff).toByte()
        buf[pos++] = (v and 0xff).toByte()
    }
    fun putLong(v: Long) {
        putInt((v ushr 32).toInt())
        putInt((v and 0xffffffffL).toInt())
    }
    fun putBytes(bytes: ByteArray) {
        check(pos + bytes.size <= maxBytes)
        bytes.copyInto(buf, pos)
        pos += bytes.size
    }
    fun putText(value: String) {
        value.encodeToByteArray(throwOnInvalidSequence = true).useWiped { raw ->
            putInt(raw.size)
            putBytes(raw)
        }
    }
    fun putId(id: DomainId) = putText(id.value)
    fun putIdentity(owner: LocalClientDeviceIdentity) {
        putId(owner.scope.organizationId)
        putId(owner.scope.companyId)
        putId(owner.scope.branchId)
        putId(owner.deviceId)
    }
    fun putMoment(moment: MonotonicMoment) {
        putId(moment.bootId)
        putLong(moment.elapsedMillis)
    }
    fun putBinding(binding: LocalClientAuthenticationBinding, version: Int) {
        if (version >= 3) {
            putByte(binding.credentialTagV3())
            putId(binding.credentialIdV3())
        } else {
            val master = binding as? LocalClientAuthenticationBinding.MasterServiceIncarnation
                ?: error("iOS credential format v$version cannot encode remote binding")
            putId(master.serviceIncarnationId)
        }
    }
    fun copyResult(): ByteArray = buf.copyOf(pos)
    fun wipe() { buf.fill(0) }
}

private class IosBinaryReader(private val buf: ByteArray) {
    private var pos = 0
    val remaining: Int get() = buf.size - pos
    fun hasRemaining(): Boolean = pos < buf.size

    fun readByte(): Byte { check(remaining >= 1); return buf[pos++] }
    fun readFlag(): Boolean = when (readByte().toInt()) {
        0 -> false
        1 -> true
        else -> error("client.credentials.flag")
    }
    fun readInt(): Int {
        check(remaining >= 4)
        val v = ((buf[pos].toInt() and 0xff) shl 24) or
            ((buf[pos + 1].toInt() and 0xff) shl 16) or
            ((buf[pos + 2].toInt() and 0xff) shl 8) or
            (buf[pos + 3].toInt() and 0xff)
        pos += 4
        return v
    }
    fun readLong(): Long {
        val hi = readInt().toLong() and 0xffffffffL
        val lo = readInt().toLong() and 0xffffffffL
        return (hi shl 32) or lo
    }
    fun readCount(max: Int): Int {
        val n = readInt()
        check(n in 0..max)
        return n
    }
    fun readBytes(len: Int): ByteArray {
        check(len in 0..remaining)
        val out = buf.copyOfRange(pos, pos + len)
        pos += len
        return out
    }
    fun readText(max: Int): String {
        val size = readInt()
        check(size in 1..max && size <= remaining)
        return readBytes(size).useWiped { it.decodeToString(throwOnInvalidSequence = true) }
    }
    fun readId(): DomainId = DomainId(readText(36))
    fun readIdentity(): LocalClientDeviceIdentity =
        LocalClientDeviceIdentity(BranchScope(readId(), readId(), readId()), readId())
    fun readMoment(): MonotonicMoment = MonotonicMoment(readId(), readLong())
    fun readBinding(version: Int): LocalClientAuthenticationBinding =
        if (version >= 3) credentialBindingV3(readByte(), readId())
        else LocalClientAuthenticationBinding.MasterServiceIncarnation(readId())
    fun readToken(): OpaqueCredential = readBytes(52).useWiped(::OpaqueCredential)
}

private fun encodeIosCredentials(
    state: StoredClientCredentials,
    owner: LocalClientDeviceIdentity,
    journalId: DomainId,
    keyId: DomainId,
): ByteArray {
    state.validate(owner)
    val out = IosBinaryWriter(MAX_CLIENT_CREDENTIAL_BYTES)
    try {
        out.putInt(when (state.formatVersion) {
            1 -> IOS_CREDENTIAL_FORMAT_V1
            2 -> IOS_CREDENTIAL_FORMAT_V2
            3 -> IOS_CREDENTIAL_FORMAT_V3
            4 -> IOS_CREDENTIAL_FORMAT_V4
            else -> error("client.credentials.format")
        })
        out.putLong(state.revision)
        out.putIdentity(owner)
        out.putId(journalId)
        out.putId(keyId)
        out.putInt(state.attempts.size)
        for (attempt in state.attempts) {
            out.putId(attempt.id)
            out.putText(attempt.login.value)
            out.putBinding(attempt.binding, state.formatVersion)
            out.putByte(if (attempt.explicitDeviceMove) 1 else 0)
        }
        out.putInt(state.sessions.size)
        for (session in state.sessions) {
            out.putId(session.localId)
            out.putId(session.identity.actorId)
            out.putText(session.login.value)
            out.putBinding(session.binding, state.formatVersion)
            out.putId(session.sessionId)
            out.putLong(session.generation.value)
            out.putMoment(session.accessExpiresAt)
            out.putMoment(session.workExpiresAt)
            out.putText(when (session.phase) {
                StoredSessionPhaseV1.RETAINED -> "RETAINED"
                StoredSessionPhaseV1.REFRESH_PENDING -> "REFRESH_PENDING"
                StoredSessionPhaseV1.REVOCATION_PENDING -> "REVOCATION_PENDING"
            })
            out.putByte(if (session.originalRevoked) 1 else 0)
            session.access.useBytes { check(it.size == 52); out.putBytes(it) }
            session.refresh.useBytes { check(it.size == 52); out.putBytes(it) }
        }
        out.putInt(state.enrollments.size)
        for (entry in state.enrollments) {
            out.putText(journalJson.encodeToString(StoredClientEnrollmentV1.serializer(), entry))
        }
        if (state.formatVersion >= 2) {
            out.putInt(state.administrations.size)
            for (entry in state.administrations) {
                out.putText(journalJson.encodeToString(StoredClientAdministrationV1.serializer(), entry))
            }
        }
        if (state.formatVersion >= 4) {
            out.putInt(state.employeeCreations.size)
            for (entry in state.employeeCreations) entry.copyWireBytes().useWiped { bytes ->
                out.putInt(bytes.size)
                out.putBytes(bytes)
            }
        }
        return out.copyResult()
    } finally {
        out.wipe()
    }
}

private fun decodeIosCredentials(
    bytes: ByteArray,
    owner: LocalClientDeviceIdentity,
    journalId: DomainId,
    keyId: DomainId,
): StoredClientCredentials {
    check(bytes.size in 1..MAX_CLIENT_CREDENTIAL_BYTES)
    val sessions = ArrayList<StoredClientSessionV1>()
    try {
        val input = IosBinaryReader(bytes)
        val version = when (input.readInt()) {
            IOS_CREDENTIAL_FORMAT_V1 -> 1
            IOS_CREDENTIAL_FORMAT_V2 -> 2
            IOS_CREDENTIAL_FORMAT_V3 -> 3
            IOS_CREDENTIAL_FORMAT_V4 -> 4
            else -> error("client.credentials.format")
        }
        val revision = input.readLong()
        check(revision >= 0L && input.readIdentity() == owner && input.readId() == journalId && input.readId() == keyId)
        val attempts = List(input.readCount(MAX_CLIENT_AUTH_RECORDS)) {
            StoredLoginAttemptV1(
                input.readId(),
                LocalLoginIdentifier(input.readText(256)),
                input.readBinding(version),
                input.readFlag(),
            )
        }
        repeat(input.readCount(MAX_CLIENT_AUTH_RECORDS - attempts.size)) {
            val localId = input.readId()
            val actor = input.readId()
            val login = LocalLoginIdentifier(input.readText(256))
            val binding = input.readBinding(version)
            val session = input.readId()
            val generation = SessionGeneration(input.readLong())
            val accessExpiry = input.readMoment()
            val workExpiry = input.readMoment()
            val phase = when (input.readText(32)) {
                "RETAINED" -> StoredSessionPhaseV1.RETAINED
                "REFRESH_PENDING" -> StoredSessionPhaseV1.REFRESH_PENDING
                "REVOCATION_PENDING" -> StoredSessionPhaseV1.REVOCATION_PENDING
                else -> error("client.credentials.phase")
            }
            val revoked = input.readFlag()
            var access: OpaqueCredential? = null
            var refresh: OpaqueCredential? = null
            try {
                access = input.readToken()
                refresh = input.readToken()
                sessions.add(
                    StoredClientSessionV1(
                        localId,
                        LocalClientIdentity(owner.scope, actor, owner.deviceId),
                        login, binding, session, generation, accessExpiry, workExpiry,
                        phase, revoked, requireNotNull(access), requireNotNull(refresh),
                    ),
                )
                access = null
                refresh = null
            } finally {
                access?.destroy()
                refresh?.destroy()
            }
        }
        val enrollments = List(input.readCount(MAX_CLIENT_ENROLLMENTS)) {
            journalJson.decodeFromString(StoredClientEnrollmentV1.serializer(), input.readText(512 * 1024))
        }
        val administrations = if (version == 1) emptyList() else List(input.readCount(MAX_CLIENT_ADMINISTRATIONS)) {
            journalJson.decodeFromString(StoredClientAdministrationV1.serializer(), input.readText(MAX_CLIENT_ADMINISTRATION_BYTES))
        }
        val employeeCreations = if (version < 4) emptyList() else List(input.readCount(MAX_CLIENT_EMPLOYEE_CREATIONS)) {
            val size = input.readInt()
            check(size in 1..MAX_CLIENT_EMPLOYEE_CREATION_BYTES && size <= input.remaining)
            input.readBytes(size).useWiped { StoredClientEmployeeCreationV1.decode(it, owner) }
        }
        check(!input.hasRemaining())
        val state = StoredClientCredentials(revision, attempts, sessions, enrollments, administrations, version, employeeCreations)
        state.validate(owner)
        encodeIosCredentials(state, owner, journalId, keyId).useWiped { check(it.contentEquals(bytes)) }
        return state
    } catch (failure: Throwable) {
        sessions.forEach { it.destroy() }
        throw failure
    }
}

private fun com.ukkera.pos.security.BranchScope.canonicalKey(): String =
    "${organizationId.value}/${companyId.value}/${branchId.value}"
