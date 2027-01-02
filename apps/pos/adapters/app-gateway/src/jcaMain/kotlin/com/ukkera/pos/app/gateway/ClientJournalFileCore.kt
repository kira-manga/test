package com.ukkera.pos.app.gateway

import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Exact retained file identity (platform stamp, compared by equality) plus content digest. */
internal data class ClientJournalMark(val stamp: Any, val digest: String)
internal class ClientJournalSnapshot(val mark: ClientJournalMark, val bytes: ByteArray) { fun clear() { bytes.fill(0) } }

/** Facts of the actual journal binding the shared engine needs; platform bindings implement this. */
internal interface ClientJournalBindingFacts {
    fun isCurrent(): Boolean
    fun permitsEnrollment(): Boolean
    fun requireCoordinates(owner: LocalClientDeviceIdentity, actor: DomainId?, journalId: DomainId, keyId: DomainId,
        protection: SelfOwnedKeyProtectionV1)
    val rootName: String
    val keyAliasNamespace: String
    val headAliasNamespace: String
    val aeadDomain: String
    val headDigestDomain: String
    val fixedKind: ClientJournalKind?
    val employeeEnrollmentCommitment: String?
    val pairedDeviceEnrollmentCommitment: String?
    val pairedActorEnrollmentCommitment: String?
}

/**
 * Platform custody seam of the shared client journal engine. Names are journal-directory relative
 * ([ARCHIVE] for archive entries). Every operation observes or acts on genuine native state.
 */
internal interface ClientJournalNative {
    /** Actual platform context, retained independently for the disposable read-view purpose. */
    fun forkReadViews(work: ClientJournalWork): ClientJournalNative
    /** Existing-only native probe; corruption and access failures must throw, never mean absent. */
    fun readViewPurposeExists(rootName: String, journalId: DomainId): Boolean
    /** Disposable purpose only, under the SAME parent's actual exclusive native custody. */
    fun quarantineReadViews(purpose: ClientReadViewPurpose)
    /** Parent/root/journal/archive directory custody; [enrollChecks] then [createDataKey] run before any creation. */
    fun openCustody(rootName: String, journalId: DomainId, archive: Boolean, enroll: Boolean,
        enrollChecks: () -> Unit, createDataKey: () -> Unit)
    fun acquireLock(enroll: Boolean)
    fun exists(name: String): Boolean
    fun archiveExists(name: String): Boolean
    fun journalNames(): Set<String>
    fun archiveNames(visit: (String) -> Unit)
    /** Opaque platform directory metadata stamp for [ARCHIVE], or null to always re-hash every archive file. */
    fun archiveDirectoryState(): Any? = null
    fun deleteArchiveIfPresent(name: String)
    fun readSnapshot(name: String, archive: Boolean, maximum: Int, allowTwoLinks: Boolean = false, force: Boolean = false): ClientJournalSnapshot
    /** Optional fast stat-only stamp for the active manifest file (null disables read-through caching). */
    fun manifestFastStamp(): Any? = null
    /** Archive entry linked exactly with the temporary (interrupted no-replace publication). */
    fun archiveLinkedWithTemporary(name: String): Boolean
    fun archiveHasTwoLinks(name: String): Boolean
    fun writeNewFile(name: String, bytes: ByteArray, maximum: Int): ClientJournalMark
    /** Completes the exact fenced ciphertext as a temporary prefix and publishes without replacement. */
    fun publishPrepared(name: String, archive: Boolean, ciphertext: ByteArray, maximum: Int, beforePublish: () -> Unit)
    /** Removes a proved duplicate temporary after publication. */
    fun removePublishedTemporary(name: String, archive: Boolean, ciphertext: ByteArray, maximum: Int, beforeRemove: () -> Unit)
    fun syncDirectories(archive: Boolean)
    fun removeWriteAhead()
    fun assertBase()
    /** Platform facts bound into every AEAD (same order Android always used). */
    fun writeAadFacts(text: (String) -> Unit, int: (Int) -> Unit, long: (Long) -> Unit)
    fun requireActive()
    // Key namespace (data key and anti-rollback heads share one OS namespace).
    fun keyNames(prefix: String): List<String>
    fun keyExists(name: String): Boolean
    fun createKey(name: String, protection: SelfOwnedKeyProtectionV1)
    fun deleteKey(name: String)
    /**
     * Atomically replaces [oldName] with [newName] when the platform stores anti-rollback heads
     * in a single atomic file (returning true to eliminate redundant create+delete double commit).
     * Platforms with key-per-entry stores keep the default false and use 2-phase createKey/deleteKey.
     */
    fun replaceHeadKey(oldName: String, newName: String, protection: SelfOwnedKeyProtectionV1): Boolean = false
    /** Inspects one key's policy; returns an opaque security observation compared by equality. */
    fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any
    fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray>
    fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray
    fun release()
}

/**
 * Anti-rollback head: zero-use named keys `prefix + sequence/digest` in the OS key namespace. A
 * successor is created before the new file cut and the predecessor pruned only after it is durable.
 */
internal class ClientJournalHead(private val native: ClientJournalNative, private val prefix: String,
    private val protection: SelfOwnedKeyProtectionV1) {
    private data class Head(val sequence: Long, val digest: String, val alias: String)
    private var retained: List<Head>? = null
    private var insideOwnedTask: Boolean = false
    private var headsVerifiedInTask: Boolean = false

    fun setOwnedTaskActive(active: Boolean) {
        insideOwnedTask = active
        headsVerifiedInTask = false
    }

    fun resetTaskVerification() { headsVerifiedInTask = false }

    fun requireAbsent() { headsVerifiedInTask = false; check(readHeads().isEmpty()) }
    fun enroll(digest: String) {
        headsVerifiedInTask = false
        check(retained == null); requireAbsent()
        val initial = head(0, digest)
        native.requireActive(); native.createKey(initial.alias, protection)
        check(readHeads() == listOf(initial)); retained = listOf(initial)
    }
    fun open(digest: String) {
        headsVerifiedInTask = false
        check(retained == null)
        val actual = readHeads()
        check(actual.isNotEmpty() && actual.last().digest == digest); retained = actual
    }
    fun requireCurrent(digest: String, force: Boolean = false) {
        val expected = checkNotNull(retained)
        if (!force && insideOwnedTask && headsVerifiedInTask) {
            native.requireActive()
            check(expected.last().digest == digest)
            return
        }
        check(readHeads() == expected && expected.last().digest == digest)
        if (insideOwnedTask) headsVerifiedInTask = true
    }
    fun requireInitial(digest: String) { requireCurrent(digest, force = true); check(retained == listOf(head(0, digest))) }
    /** Read-only complete head census: no missing or prepared successor head is settled. */
    fun requireSettledNamespace() { headsVerifiedInTask = false; check(retained == null && readHeads().size == 1) }
    fun settledSequence(digest: String): Long { requireCurrent(digest); pruneOld(); return checkNotNull(retained).single().sequence }
    fun prepare(previousSequence: Long, previousDigest: String, nextDigest: String) {
        requireCurrent(previousDigest)
        val old = head(previousSequence, previousDigest)
        check(retained == listOf(old) && previousDigest != nextDigest)
        val next = head(Math.addExact(old.sequence, 1), nextDigest)
        headsVerifiedInTask = false
        native.requireActive()
        val expected = if (native.replaceHeadKey(old.alias, next.alias, protection)) {
            listOf(next)
        } else {
            native.createKey(next.alias, protection)
            listOf(old, next)
        }
        check(readHeads() == expected); retained = expected
        if (insideOwnedTask) headsVerifiedInTask = true
    }
    fun recoverPrepared(previousSequence: Long, previousDigest: String, nextDigest: String) {
        headsVerifiedInTask = false
        check(retained == null && previousDigest != nextDigest)
        val old = head(previousSequence, previousDigest)
        val next = head(Math.addExact(previousSequence, 1), nextDigest)
        val actual = readHeads()
        check(actual == listOf(next) || actual == listOf(old, next)); retained = actual
    }
    fun finishPrepared(nextDigest: String) { requireCurrent(nextDigest); pruneOld(); requireCurrent(nextDigest, force = true) }
    private fun pruneOld() {
        val actual = checkNotNull(retained)
        if (!insideOwnedTask || !headsVerifiedInTask) {
            check(readHeads() == actual)
            if (insideOwnedTask) headsVerifiedInTask = true
        } else {
            native.requireActive()
        }
        if (actual.size == 1) return
        check(actual.size == 2)
        headsVerifiedInTask = false
        native.requireActive(); native.deleteKey(actual.first().alias)
        check(readHeads() == listOf(actual.last())); retained = listOf(actual.last())
        if (insideOwnedTask) headsVerifiedInTask = true
    }
    private fun readHeads(): List<Head> {
        native.requireActive()
        val found = ArrayList<Head>(2)
        val journalPrefix = prefix.removeSuffix("/").substringBeforeLast("/") + "/"
        for (name in native.keyNames(journalPrefix)) {
            check(name.startsWith(prefix))
            check(found.size < 2)
            val suffix = name.removePrefix(prefix)
            check(suffix.length == 81 && suffix[16] == '/' && suffix.take(16).all { it in '0'..'9' || it in 'a'..'f' })
            val sequence = suffix.take(16).toLong(16)
            val value = head(sequence, suffix.drop(17))
            check(value.alias == name && found.none { it.sequence == sequence })
            native.inspectKey(name, protection)
            found.add(value)
        }
        native.requireActive()
        val result = found.sortedBy { it.sequence }
        if (result.size == 2) check(result[0].sequence < Long.MAX_VALUE && result[1].sequence == result[0].sequence + 1)
        return result
    }
    private fun head(sequence: Long, digest: String): Head {
        check(sequence >= 0 && digest.length == 64 && digest.all { it in '0'..'9' || it in 'a'..'f' })
        return Head(sequence, digest, prefix + sequence.toString(16).padStart(16, '0') + "/" + digest)
    }
}

/**
 * Shared same-lifetime client journal engine (Android and desktop): encrypted manifest, immutable
 * archives, write-ahead + anti-rollback head protocol, census and key witness. Platforms supply only
 * [ClientJournalNative] custody and the initial manifest. All native work runs in [work].
 */
internal abstract class ClientJournalFileCore(
    val deviceOwner: LocalClientDeviceIdentity,
    val actorId: DomainId?,
    val journalId: DomainId,
    val keyId: DomainId,
    private val protection: SelfOwnedKeyProtectionV1,
    protected val work: ClientJournalWork,
    private val binding: ClientJournalBindingFacts,
    private val native: ClientJournalNative,
) {
    init { binding.requireCoordinates(deviceOwner, actorId, journalId, keyId, protection) }
    val kind: ClientJournalKind = binding.fixedKind ?: if (actorId == null) ClientJournalKind.CREDENTIALS else ClientJournalKind.INTENTS
    private enum class Phase { NEW, OPENING, OPEN, CLOSE_STARTED, CLOSED }
    @Volatile private var phase = Phase.NEW
    private var manifestStamp: ClientJournalMark? = null
    private var archiveStamps: java.util.TreeMap<String, ClientJournalMark>? = null
    private var sealedArchiveIndex: HashMap<OperationId, String>? = null
    private var sealedSegmentFileCount: Int = 0
    private var verifiedArchiveDirState: Any? = null
    private var cachedArchiveTailBytes: ByteArray? = null
    private var cachedCompleteDigest: Pair<String, String>? = null
    private var intentArchiveCensus: IntentArchiveCensus? = null
    private var keySecurity: Any? = null
    private var keyWitness: ByteArray? = null
    private var keyWitnessDigest: ByteArray? = null
    private var keyWitnessVerifiedSinceError: Boolean = false
    private var insideOwnedTask: Boolean = false
    private var keyVerifiedInCurrentTask: Boolean = false
    private var taskMutatedNative: Boolean = false
    private var head: ClientJournalHead? = null
    @Volatile protected var headAdmitted: Boolean = false
        private set
    private var recoveredWriteHead = false
    @Volatile private var readViewStore: ProtectedClientReadViews? = null

    private data class IntentArchiveCensus(
        val archiveDirState: Any,
        val archivedCount: Long,
        val sealedSegmentCount: Long,
        val sealedArchivedCount: Long,
        val sealedHeadDigest: String?,
        val prunedSegmentFloor: Long,
        val prunedArchivedCount: Long,
        val prunedHeadDigest: String?,
        val sourceRecords: List<StoredClientDocumentarySourceV1>,
    )

    internal data class ArchiveInventorySummary(
        val totalCount: Long,
        val looseCount: Long,
        val sealedSegmentCount: Long,
        val sealedArchivedCount: Long,
        val sealedHeadDigest: String?,
    )
    private val alias: String get() = binding.keyAliasNamespace + journalId.value + "/" + keyId.value
    private val intents: Boolean get() = kind == ClientJournalKind.INTENTS
    private val maximumManifest: Int get() = when (kind) {
        ClientJournalKind.CREDENTIALS -> MAX_CLIENT_CREDENTIAL_BYTES
        ClientJournalKind.INTENTS -> MAX_CLIENT_INTENT_MANIFEST_BYTES
        ClientJournalKind.ACTOR_ALLOCATIONS -> MAX_PAIRED_ACTOR_ALLOCATION_BYTES
        ClientJournalKind.READ_VIEWS_V1 -> MAX_CLIENT_READ_VIEW_BYTES_V1
    }

    /** Platform/kind-specific original empty manifest for explicit first enrollment only. */
    protected abstract fun initialManifest(): ByteArray

    fun openNative(enroll: Boolean, recoverWrites: Boolean, onSettledNamespace: (() -> Unit)? = null) {
        check(phase == Phase.NEW)
        known(!enroll || !recoverWrites, "open_enroll_recover_conflict")
        known(binding.isCurrent() && (!enroll || binding.permitsEnrollment()), "open_binding_not_current")
        phase = Phase.OPENING
        head = ClientJournalHead(native, "${binding.headAliasNamespace}${journalId.value}/${keyId.value}/", protection)
        native.openCustody(binding.rootName, journalId, intents, enroll, enrollChecks = {
            known(binding.permitsEnrollment(), "enroll_not_permitted")
            // The original fixed key alias is the once-only native enrollment intent, created BEFORE
            // filesystem creation. A partial/unknown intent is never replaced.
            known(!native.keyExists(alias), "enroll_key_exists")
            known(native.keyNames("${binding.keyAliasNamespace}${journalId.value}/").isEmpty(), "enroll_key_namespace_nonempty")
            requireNotNull(head).requireAbsent()
        }, createDataKey = { native.createKey(alias, protection) })
        val hasWriteAhead = !enroll && native.exists(ClientJournalWriteCodecV1.FILE_NAME)
        val hasTemporary = !enroll && native.exists(TEMPORARY)
        if (!enroll) {
            known((!hasWriteAhead && !hasTemporary) || (recoverWrites && hasWriteAhead), "open_pending_write_unrecovered")
            checkNames(pending = hasTemporary, writeAhead = hasWriteAhead)
        }
        native.acquireLock(enroll)
        phase = Phase.OPEN
        native.assertBase()
        if (!enroll && !hasWriteAhead && !hasTemporary && onSettledNamespace != null) {
            // Optional disposable-cache recovery proof only. Absence probes alone cannot
            // prove a settled original: acquire actual exclusion, census exact names and all
            // original native heads first. Any earlier failure leaves this proof unavailable.
            checkNames()
            requireNotNull(head).requireSettledNamespace()
            native.assertBase()
            onSettledNamespace()
        }
        if (enroll) createInitialManifest()
        checkNames(pending = hasTemporary, writeAhead = hasWriteAhead)
        val snapshot = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES)
        try {
            manifestStamp = snapshot.mark
            inspectDataKey()
            decrypt(snapshot.bytes, "manifest", maximumManifest).useWiped { plain -> keyWitnessDigest = digest(plain) }
            keyWitness = snapshot.bytes.copyOf()
        } finally { snapshot.clear() }
        checkedKey(force = true)
        if (hasWriteAhead) recoverPreparedWrite()
        checkNames()
    }

    fun admitNativeHead(enroll: Boolean) {
        known(!headAdmitted, "head_already_admitted")
        val digest = completeDigest()
        when {
            enroll -> requireNotNull(head).enroll(digest)
            recoveredWriteHead -> requireNotNull(head).requireCurrent(digest)
            else -> requireNotNull(head).open(digest)
        }
        headAdmitted = true
    }

    /**
     * Attach the delivered owner after the native-open task has settled. Attachment does
     * no native IO and therefore must not require that already completed task's segment.
     * Later IO still enters its own watched work segment; retirement, process continuity
     * and uncertain close are fenced by this same retained work owner.
     */
    protected fun attachAdmittedOwner(owner: ClientJournalPhysicalOwner) {
        known(phase == Phase.OPEN && headAdmitted, "attach_not_open")
        work.attachSuccessfulOwner(owner)
        known(work.isCurrentOwner(owner), "attach_owner_not_current")
    }

    /** Sequence-zero complete head: the FIRST journal never held work. */
    protected fun requireInitialHead() = requireNotNull(head).requireInitial(completeDigest())

    private fun createInitialManifest() {
        known(binding.permitsEnrollment() && !native.exists(MANIFEST), "init_manifest_conflict")
        initialManifest().useWiped { plain ->
            // No witness exists yet: inspect (not witness-check) the newly created original key.
            encrypt(plain, "manifest", checked = false).useWiped { native.writeNewFile(MANIFEST, it, maximumManifest + ENVELOPE_BYTES) }
        }
    }

    private fun clearArchiveDigestCache() {
        cachedArchiveTailBytes?.fill(0)
        cachedArchiveTailBytes = null
        cachedCompleteDigest = null
    }

    private fun currentArchiveTailBytes(): ByteArray {
        cachedArchiveTailBytes?.let { return it }
        val built = if (!intents) {
            "0\n".encodeToByteArray()
        } else {
            val stamps = requireNotNull(archiveStamps)
            val out = java.io.ByteArrayOutputStream(stamps.size * 112 + 16)
            fun field(value: String) {
                out.write(value.encodeToByteArray())
                out.write('\n'.code)
            }
            field(stamps.size.toString())
            for ((name, mark) in stamps) { field(name); field(mark.digest) }
            out.toByteArray()
        }
        cachedArchiveTailBytes = built
        return built
    }

    private fun updateCompleteDigestHeader(hash: MessageDigest, manifestDigest: String) {
        fun field(value: String) { (value + "\n").encodeToByteArray().useWiped(hash::update) }
        field(binding.headDigestDomain)
        binding.employeeEnrollmentCommitment?.let(::field)
        binding.pairedDeviceEnrollmentCommitment?.let(::field)
        binding.pairedActorEnrollmentCommitment?.let(::field)
        field(journalId.value); field(keyId.value); field(manifestDigest)
    }

    private fun completeDigest(
        manifestDigest: String = requireNotNull(manifestStamp).digest,
    ): String {
        if (manifestDigest == manifestStamp?.digest) {
            cachedCompleteDigest?.let { (cachedManifest, cachedDigest) ->
                if (cachedManifest == manifestDigest) return cachedDigest
            }
        }
        val hash = MessageDigest.getInstance("SHA-256")
        updateCompleteDigestHeader(hash, manifestDigest)
        hash.update(currentArchiveTailBytes())
        val computed = hash.digest().useWiped(::encodeHex)
        if (manifestDigest == manifestStamp?.digest) {
            cachedCompleteDigest = manifestDigest to computed
        }
        return computed
    }

    private fun completeDigestWithArchiveDelta(
        manifestDigest: String,
        addedName: String?,
        addedDigest: String?,
        removedNames: Set<String> = emptySet(),
    ): String {
        val hash = MessageDigest.getInstance("SHA-256")
        updateCompleteDigestHeader(hash, manifestDigest)
        fun field(value: String) { (value + "\n").encodeToByteArray().useWiped(hash::update) }
        if (!intents) {
            field("0")
        } else {
            val stamps = requireNotNull(archiveStamps)
            val finalSize = stamps.size - removedNames.size + (if (addedName != null) 1 else 0)
            field(finalSize.toString())
            var inserted = addedName == null
            for ((name, mark) in stamps) {
                if (name in removedNames) continue
                if (!inserted && addedName!! < name) {
                    field(addedName); field(addedDigest!!)
                    inserted = true
                }
                field(name); field(mark.digest)
            }
            if (!inserted) {
                field(addedName!!); field(addedDigest!!)
            }
        }
        return hash.digest().useWiped(::encodeHex)
    }

    suspend fun <T> owned(prepare: () -> ClientJournalTask<T>): ClientJournalOutcome<T> =
        work.run {
            val task = prepare()
            try {
                object : ClientJournalTask<T> {
                    override fun execute(): T {
                        insideOwnedTask = true
                        keyVerifiedInCurrentTask = false
                        taskMutatedNative = false
                        head?.setOwnedTaskActive(true)
                        try {
                            assertContinuity()
                            val value = task.execute()
                            try {
                                if (taskMutatedNative) {
                                    keyVerifiedInCurrentTask = false
                                    head?.resetTaskVerification()
                                }
                                assertContinuity()
                                return value
                            } catch (failure: Throwable) { task.discard(value); throw failure }
                        } finally {
                            insideOwnedTask = false
                            keyVerifiedInCurrentTask = false
                            taskMutatedNative = false
                            head?.setOwnedTaskActive(false)
                        }
                    }
                    override fun discard(value: T) { task.discard(value) }
                    override fun clearInputs() { task.clearInputs() }
                }
            } catch (failure: Throwable) { task.clearInputs(); throw failure }
        }

    internal fun currentManifestFastStamp(): Any? = if (phase == Phase.OPEN) native.manifestFastStamp() else null

    internal fun readViews(): LocalClientReadViewStore = synchronized(this) {
        check(kind == ClientJournalKind.INTENTS && actorId != null)
        readViewStore ?: ProtectedClientReadViews(this).also { readViewStore = it }
    }

    // The acquisition binding is consumed by native handoff. After delivery only
    // this exact successful owner's retained work/native lifetime can lend a child.
    // It grants no RPC access; every private projection still comes from the Master.
    internal fun readViewParentCurrent(): Boolean = phase == Phase.OPEN && headAdmitted &&
        work.hasCurrentSuccessfulOwner()

    internal fun readViewPurpose(): ClientReadViewPurpose {
        check(kind == ClientJournalKind.INTENTS && actorId != null && readViewParentCurrent())
        return ClientReadViewPurpose(this, binding, protection,
            { lease -> work.derivedReadViewWork(lease) }, { derivedWork -> native.forkReadViews(derivedWork) })
    }

    internal suspend fun quarantineReadViews(purpose: ClientReadViewPurpose): Boolean {
        if (!purpose.belongsTo(this) || !readViewParentCurrent() || readViewStore?.nativeResourcesClosed != true) return false
        return owned {
            object : ClientJournalTask<Unit> {
                override fun execute() {
                    check(purpose.belongsTo(this@ClientJournalFileCore) && readViewParentCurrent() &&
                        readViewStore?.nativeResourcesClosed == true)
                    native.quarantineReadViews(purpose)
                    check(readViewParentCurrent())
                }
                override fun discard(value: Unit) = Unit
                override fun clearInputs() = Unit
            }
        } is ClientJournalOutcome.Value
    }

    suspend fun closeView() {
        val (retired, child) = synchronized(this) { work.retireView() to readViewStore }
        try { child?.close() } finally { retired.await() }
    }
    suspend fun closeOwner() {
        val child = synchronized(this) { work.retireView(); readViewStore }
        try { child?.close() } catch (failure: Throwable) {
            // An unconfirmed child may still own native work. Keep this parent's real
            // exclusion so another process cannot replace that child's namespace.
            work.nativeClosureUnknown()
            throw failure
        }
        work.requestClose { closeNative() }.await()
    }

    fun readManifest(maximumBytes: Int): ByteArray {
        known(maximumBytes == maximumManifest, "manifest_max_mismatch")
        native.assertBase()
        val snapshot = native.readSnapshot(MANIFEST, false, maximumBytes + ENVELOPE_BYTES)
        try {
            known(snapshot.mark == manifestStamp, "manifest_stamp_mismatch")
            checkedKey()
            val plain = decrypt(snapshot.bytes, "manifest", maximumBytes)
            try { native.assertBase(); checkedKey(); return plain }
            catch (failure: Throwable) { plain.fill(0); throw failure }
        } finally { snapshot.clear() }
    }

    fun replaceManifest(plaintext: ByteArray, maximumBytes: Int) {
        known(maximumBytes == maximumManifest && plaintext.size in 1..maximumBytes, "manifest_replace_bounds")
        assertContinuity()
        encrypt(plaintext, "manifest").useWiped { encrypted -> writeForced(MANIFEST, null, encrypted) }
        assertContinuity()
    }

    fun visitArchives(visit: (OperationId, ByteArray) -> Unit): Long {
        val summary = visitArchiveInventory(
            visitLoose = visit,
            onSealedSegment = { segName, plain ->
                val index = ClientArchiveSegmentCodecV2.readIndex(plain, ClientArchiveSegmentCodecV2.parseSegmentIndex(segName))
                for (opId in index.operationIds) {
                    val entryBytes = checkNotNull(ClientArchiveSegmentCodecV2.extractEntry(plain, opId, index.segmentIndex))
                    entryBytes.useWiped { visit(opId, it) }
                }
            },
        )
        return summary.totalCount
    }

    internal fun visitArchiveInventory(
        visitLoose: (OperationId, ByteArray) -> Unit,
        onSealedOperation: (OperationId) -> Unit = {},
        onSealedSegment: ((String, ByteArray) -> Unit)? = null,
        prunedSegmentFloor: Long = 0L,
        prunedHeadDigest: String? = null,
    ): ArchiveInventorySummary {
        known(intents && prunedSegmentFloor >= 0L, "archive_inv_precondition")
        native.assertBase()
        checkedKey()
        val previous = archiveStamps
        val dirBefore = native.archiveDirectoryState()
        val observed = java.util.TreeMap<String, ClientJournalMark>()
        val looseIds = HashSet<OperationId>()
        val segments = ArrayList<Triple<Long, String, ClientJournalMark>>()
        native.archiveNames { name ->
            known(name !in observed && observed.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1, "archive_inv_bounds")
            val segIndex = ClientArchiveSegmentCodecV2.parseSegmentIndex(name)
            if (segIndex != null) {
                val snapshot = native.readSnapshot(name, true, MAX_SEGMENT_ENVELOPE_BYTES)
                try {
                    if (previous != null) known(previous[name] == snapshot.mark, "archive_seg_stamp")
                    observed[name] = snapshot.mark
                    segments += Triple(segIndex, name, snapshot.mark)
                } finally { snapshot.clear() }
            } else {
                val id = archiveId(name)
                val snapshot = native.readSnapshot(name, true, MAX_CLIENT_ENTRY_BYTES + ENVELOPE_BYTES)
                try {
                    if (previous != null) known(previous[name] == snapshot.mark, "archive_loose_stamp")
                    decrypt(snapshot.bytes, "archive/" + id.value, MAX_CLIENT_ENTRY_BYTES).useWiped { visitLoose(id, it) }
                    observed[name] = snapshot.mark
                    known(looseIds.add(id), "archive_loose_dup")
                } finally { snapshot.clear() }
            }
        }
        if (previous != null) known(previous.keys == observed.keys, "archive_keys_changed")
        segments.sortBy { it.first }
        val newSealedIndex = HashMap<OperationId, String>(segments.size * ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT)
        var expectedPrevDigest: String? = prunedHeadDigest
        for (i in segments.indices) {
            val (segIndex, segName, segMark) = segments[i]
            known(segIndex == prunedSegmentFloor + (i + 1).toLong(), "archive_seg_sequence")
            val snapshot = native.readSnapshot(segName, true, MAX_SEGMENT_ENVELOPE_BYTES)
            try {
                known(snapshot.mark == segMark, "archive_seg_recheck_stamp")
                decrypt(snapshot.bytes, "archive-segment/" + segName, ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
                    val parsed = ClientArchiveSegmentCodecV2.readIndex(plain, expectedSegmentIndex = segIndex)
                    known(parsed.previousSegmentDigest == expectedPrevDigest, "archive_seg_chain")
                    for (opId in parsed.operationIds) {
                        known(opId !in looseIds, "archive_seg_loose_dup")
                        known(newSealedIndex.put(opId, segName) == null, "archive_seg_op_dup")
                        onSealedOperation(opId)
                    }
                    onSealedSegment?.invoke(segName, plain)
                }
            } finally { snapshot.clear() }
            expectedPrevDigest = segMark.digest
        }
        native.assertBase(); checkedKey()
        val dirAfter = native.archiveDirectoryState()
        archiveStamps = observed
        sealedArchiveIndex = newSealedIndex
        sealedSegmentFileCount = segments.size
        clearArchiveDigestCache()
        verifiedArchiveDirState = if (dirBefore != null && dirBefore == dirAfter) dirAfter else null
        return ArchiveInventorySummary(
            totalCount = Math.addExact(looseIds.size.toLong(), newSealedIndex.size.toLong()),
            looseCount = looseIds.size.toLong(),
            sealedSegmentCount = Math.addExact(prunedSegmentFloor, segments.size.toLong()),
            sealedArchivedCount = newSealedIndex.size.toLong(),
            sealedHeadDigest = expectedPrevDigest,
        )
    }

    internal fun hasVerifiedArchiveCensus(
        archivedCount: Long,
        sealedSegmentCount: Long,
        sealedArchivedCount: Long,
        sealedHeadDigest: String?,
        sourceRecords: List<StoredClientDocumentarySourceV1>,
        prunedSegmentFloor: Long = 0L,
        prunedArchivedCount: Long = 0L,
        prunedHeadDigest: String? = null,
    ): Boolean {
        if (!intents || phase != Phase.OPEN || !headAdmitted) return false
        val census = intentArchiveCensus ?: return false
        val expected = archiveStamps ?: return false
        val sealedIndex = sealedArchiveIndex ?: return false
        val dirState = verifiedArchiveDirState ?: return false
        val currentDirState = native.archiveDirectoryState() ?: return false
        val onDiskTotal = Math.addExact((expected.size - sealedSegmentFileCount).toLong(), sealedIndex.size.toLong())
        val expectedActiveSegments = sealedSegmentCount - prunedSegmentFloor
        val expectedActiveSealed = sealedArchivedCount - prunedArchivedCount
        return currentDirState == dirState && census.archiveDirState == dirState &&
            census.archivedCount == archivedCount && Math.addExact(onDiskTotal, prunedArchivedCount) == archivedCount &&
            census.sealedSegmentCount == sealedSegmentCount && sealedSegmentFileCount.toLong() == expectedActiveSegments &&
            census.sealedArchivedCount == sealedArchivedCount && sealedIndex.size.toLong() == expectedActiveSealed &&
            census.sealedHeadDigest == sealedHeadDigest &&
            census.prunedSegmentFloor == prunedSegmentFloor &&
            census.prunedArchivedCount == prunedArchivedCount &&
            census.prunedHeadDigest == prunedHeadDigest &&
            census.sourceRecords == sourceRecords
    }

    internal fun recordVerifiedArchiveCensus(
        archivedCount: Long,
        sealedSegmentCount: Long,
        sealedArchivedCount: Long,
        sealedHeadDigest: String?,
        sourceRecords: List<StoredClientDocumentarySourceV1>,
        prunedSegmentFloor: Long = 0L,
        prunedArchivedCount: Long = 0L,
        prunedHeadDigest: String? = null,
    ) {
        if (!intents || phase != Phase.OPEN) { intentArchiveCensus = null; return }
        val expected = archiveStamps
        val sealedIndex = sealedArchiveIndex
        val dirState = verifiedArchiveDirState
        val onDiskTotal = if (expected != null && sealedIndex != null) {
            Math.addExact((expected.size - sealedSegmentFileCount).toLong(), sealedIndex.size.toLong())
        } else -1L
        val expectedActiveSegments = sealedSegmentCount - prunedSegmentFloor
        val expectedActiveSealed = sealedArchivedCount - prunedArchivedCount
        intentArchiveCensus = if (expected != null && sealedIndex != null && dirState != null &&
            Math.addExact(onDiskTotal, prunedArchivedCount) == archivedCount &&
            sealedSegmentFileCount.toLong() == expectedActiveSegments &&
            sealedIndex.size.toLong() == expectedActiveSealed
        ) {
            IntentArchiveCensus(
                dirState,
                archivedCount,
                sealedSegmentCount,
                sealedArchivedCount,
                sealedHeadDigest,
                prunedSegmentFloor,
                prunedArchivedCount,
                prunedHeadDigest,
                sourceRecords,
            )
        } else null
    }

    internal fun invalidateVerifiedArchiveCensus() { intentArchiveCensus = null }

    internal fun hasArchive(operationId: OperationId): Boolean {
        known(intents, "not_intent_journal")
        val expected = requireNotNull(archiveStamps)
        if (archiveName(operationId) in expected) return true
        return sealedArchiveIndex?.containsKey(operationId) == true
    }

    internal fun archiveCount(): Long {
        known(intents, "not_intent_journal")
        val expected = requireNotNull(archiveStamps)
        val sealedCount = sealedArchiveIndex?.size?.toLong() ?: 0L
        return Math.addExact((expected.size - sealedSegmentFileCount).toLong(), sealedCount)
    }

    internal fun archiveFileCount(): Int {
        known(intents, "not_intent_journal")
        return requireNotNull(archiveStamps).size
    }

    internal fun looseArchiveOperationIds(): List<OperationId> {
        known(intents, "not_intent_journal")
        val expected = requireNotNull(archiveStamps)
        val out = ArrayList<OperationId>(expected.size - sealedSegmentFileCount)
        for (name in expected.keys) {
            if (!ClientArchiveSegmentCodecV2.isSegmentName(name)) {
                out += archiveId(name)
            }
        }
        return out
    }

    internal fun readLooseArchiveIfPresent(operationId: OperationId, decode: (ByteArray) -> Unit): Boolean {
        known(intents, "not_intent_journal")
        val name = archiveName(operationId)
        val expectedMark = requireNotNull(archiveStamps)[name] ?: return false
        native.assertBase()
        val snapshot = native.readSnapshot(name, true, MAX_CLIENT_ENTRY_BYTES + ENVELOPE_BYTES)
        try {
            known(snapshot.mark == expectedMark, "loose_archive_stamp")
            checkedKey()
            decrypt(snapshot.bytes, "archive/" + operationId.value, MAX_CLIENT_ENTRY_BYTES).useWiped(decode)
        } finally { snapshot.clear() }
        native.assertBase(); checkedKey()
        return true
    }

    internal fun readArchiveIfPresent(operationId: OperationId, decode: (ByteArray) -> Unit): Boolean {
        known(intents, "not_intent_journal")
        if (readLooseArchiveIfPresent(operationId, decode)) return true
        val segName = sealedArchiveIndex?.get(operationId) ?: return false
        val expectedMark = requireNotNull(archiveStamps)[segName] ?: error("client.journal.unavailable:sealed_seg_missing")
        native.assertBase()
        val snapshot = native.readSnapshot(segName, true, MAX_SEGMENT_ENVELOPE_BYTES)
        try {
            known(snapshot.mark == expectedMark, "sealed_seg_stamp")
            checkedKey()
            decrypt(snapshot.bytes, "archive-segment/" + segName, ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
                val extracted = ClientArchiveSegmentCodecV2.extractEntry(
                    plain,
                    operationId,
                    ClientArchiveSegmentCodecV2.parseSegmentIndex(segName),
                ) ?: error("client.journal.unavailable:sealed_entry_missing")
                extracted.useWiped(decode)
            }
        } finally { snapshot.clear() }
        native.assertBase(); checkedKey()
        return true
    }

    internal fun inspectSealedSegment(
        segmentName: String,
        visit: (segmentDigestHex: String, plaintext: ByteArray, ciphertextByteCount: Long) -> Unit,
    ) {
        known(intents && ClientArchiveSegmentCodecV2.isSegmentName(segmentName), "inspect_seg_name")
        val expectedMark = requireNotNull(archiveStamps)[segmentName] ?: error("client.journal.unavailable:inspect_seg_missing")
        native.assertBase()
        val snapshot = native.readSnapshot(segmentName, true, MAX_SEGMENT_ENVELOPE_BYTES)
        try {
            known(snapshot.mark == expectedMark, "inspect_seg_stamp")
            val byteCount = snapshot.bytes.size.toLong()
            checkedKey()
            decrypt(snapshot.bytes, "archive-segment/" + segmentName, ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
                visit(snapshot.mark.digest, plain, byteCount)
            }
        } finally { snapshot.clear() }
        native.assertBase(); checkedKey()
    }

    internal fun pruneSegments(
        prunedSegmentNames: List<String>,
        prunedOperationIds: List<OperationId>,
        buildNextManifestPlaintext: () -> ByteArray,
    ) {
        known(intents && prunedSegmentNames.size in 1..ClientJournalWriteCodecV1.MAX_PRUNE_SEGMENTS, "prune_args")
        val sortedNames = prunedSegmentNames.sorted()
        known(sortedNames.distinct().size == sortedNames.size, "prune_dup_names")
        assertContinuity()
        known(headAdmitted, "prune_head_unadmitted")
        val retained = requireNotNull(archiveStamps)
        known(sortedNames.all { ClientArchiveSegmentCodecV2.isSegmentName(it) && it in retained }, "prune_missing_seg")
        val removedSet = sortedNames.toHashSet()
        intentArchiveCensus = null
        val beforeDigest = completeDigest()
        val sequence = requireNotNull(head).settledSequence(beforeDigest)
        val encryptedManifest = buildNextManifestPlaintext().useWiped { plain ->
            known(plain.size in 1..maximumManifest, "prune_manifest_bounds")
            encrypt(plain, "manifest")
        }
        try {
            val manifestDigest = digest(encryptedManifest).useWiped(::encodeHex)
            val nextDigest = completeDigestWithArchiveDelta(
                manifestDigest = manifestDigest,
                addedName = null,
                addedDigest = null,
                removedNames = removedSet,
            )
            val write = ClientJournalWrite.Prune(
                previousSequence = sequence,
                previousDigest = beforeDigest,
                nextDigest = nextDigest,
                prunedSegmentNames = sortedNames,
                manifestCiphertext = encryptedManifest.copyOf(),
            )
            try {
                val ahead = ClientJournalWriteCodecV1.encode(
                    write,
                    maximumManifest + ENVELOPE_BYTES,
                ).useWiped { encoded ->
                    native.writeNewFile(ClientJournalWriteCodecV1.FILE_NAME, encoded, maximumWriteAhead)
                }
                native.assertBase(); checkNames(writeAhead = true); requireWriteAhead(ahead)
                known(completeDigest() == beforeDigest, "prune_pre_digest")
                taskMutatedNative = true
                checkedKey()
                requireNotNull(head).prepare(sequence, beforeDigest, write.nextDigest)
                finishPreparedPrune(write, ahead, prunedOperationIds)
                assertContinuity()
            } finally { write.clear() }
        } finally {
            encryptedManifest.fill(0)
        }
    }

    fun appendArchive(operationId: OperationId, plaintext: ByteArray) {
        known(intents && plaintext.size in 1..MAX_CLIENT_ENTRY_BYTES, "append_archive_bounds")
        val name = archiveName(operationId)
        assertContinuity()
        val retained = requireNotNull(archiveStamps)
        known(name !in retained && sealedArchiveIndex?.containsKey(operationId) != true && retained.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1, "append_archive_conflict")
        intentArchiveCensus = null
        encrypt(plaintext, "archive/" + operationId.value).useWiped { encrypted -> writeForced(name, operationId, encrypted) }
        assertContinuity()
    }

    internal fun compactArchives(
        segmentName: String,
        compactedOperationIds: List<OperationId>,
        segmentPlaintext: ByteArray,
        buildNextManifestPlaintext: (segmentCiphertextDigest: String) -> ByteArray,
    ): String {
        known(intents && ClientArchiveSegmentCodecV2.isSegmentName(segmentName), "compact_seg_name")
        known(compactedOperationIds.size in 1..ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT, "compact_op_count")
        known(segmentPlaintext.size in 1..ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES, "compact_plain_bounds")
        assertContinuity()
        known(headAdmitted, "compact_head_unadmitted")
        val retained = requireNotNull(archiveStamps)
        known(segmentName !in retained && retained.size <= CLIENT_JOURNAL_MAX_ARCHIVES_V1, "compact_seg_exists")
        val compactedNames = compactedOperationIds.map(::archiveName).sorted()
        known(compactedNames.size == compactedOperationIds.size && compactedNames.all { it in retained }, "compact_missing_loose")
        val compactedNameSet = compactedNames.toHashSet()
        intentArchiveCensus = null
        val beforeDigest = completeDigest()
        val sequence = requireNotNull(head).settledSequence(beforeDigest)
        val segmentCiphertext = encrypt(segmentPlaintext, "archive-segment/" + segmentName)
        var manifestCiphertext: ByteArray? = null
        try {
            val segmentDigest = digest(segmentCiphertext).useWiped(::encodeHex)
            val nextManifestBytes = buildNextManifestPlaintext(segmentDigest)
            val encryptedManifest = nextManifestBytes.useWiped { plain ->
                known(plain.size in 1..maximumManifest, "compact_manifest_bounds")
                encrypt(plain, "manifest")
            }
            manifestCiphertext = encryptedManifest
            val manifestDigest = digest(encryptedManifest).useWiped(::encodeHex)
            val nextDigest = completeDigestWithArchiveDelta(
                manifestDigest = manifestDigest,
                addedName = segmentName,
                addedDigest = segmentDigest,
                removedNames = compactedNameSet,
            )
            val write = ClientJournalWrite.Compact(
                previousSequence = sequence,
                previousDigest = beforeDigest,
                nextDigest = nextDigest,
                segmentName = segmentName,
                compactedNames = compactedNames,
                segmentCiphertext = segmentCiphertext.copyOf(),
                manifestCiphertext = encryptedManifest.copyOf(),
            )
            try {
                val ahead = ClientJournalWriteCodecV1.encode(
                    write,
                    maximumManifest + ENVELOPE_BYTES,
                    MAX_SEGMENT_ENVELOPE_BYTES,
                ).useWiped { encoded ->
                    native.writeNewFile(ClientJournalWriteCodecV1.FILE_NAME, encoded, maximumWriteAhead)
                }
                native.assertBase(); checkNames(writeAhead = true); requireWriteAhead(ahead)
                known(completeDigest() == beforeDigest, "compact_pre_digest")
                taskMutatedNative = true
                checkedKey()
                requireNotNull(head).prepare(sequence, beforeDigest, write.nextDigest)
                finishPreparedCompaction(write, ahead)
                assertContinuity()
                return segmentDigest
            } finally { write.clear() }
        } finally {
            segmentCiphertext.fill(0)
            manifestCiphertext?.fill(0)
        }
    }

    fun assertContinuity() {
        native.assertBase(); checkNames()
        val current = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES)
        try { known(current.mark == manifestStamp, "continuity_manifest_stamp") } finally { current.clear() }
        if (intents) checkArchiveMarks()
        checkedKey()
        if (headAdmitted) requireNotNull(head).requireCurrent(completeDigest())
        native.assertBase()
    }

    private fun checkNames(pending: Boolean = false, writeAhead: Boolean = false) {
        val allowed = mutableSetOf(LOCK, MANIFEST)
        if (intents) allowed.add(ARCHIVE)
        if (pending) allowed.add(TEMPORARY)
        if (writeAhead) allowed.add(ClientJournalWriteCodecV1.FILE_NAME)
        known(native.journalNames() == allowed, "journal_names_mismatch")
    }

    private fun checkArchiveNamesMatchExpected(expected: Map<String, ClientJournalMark>) {
        val seen = HashSet<String>(expected.size * 2 + 1)
        native.archiveNames { name ->
            validateArchiveFileName(name)
            known(name in expected && seen.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 && seen.add(name), "archive_name_unexpected")
        }
        known(seen.size == expected.size, "archive_count_mismatch")
    }

    private fun checkArchiveMarks() {
        val expected = requireNotNull(archiveStamps)
        if (headAdmitted && verifiedArchiveDirState != null) {
            val currentDirState = native.archiveDirectoryState()
            if (currentDirState != null && currentDirState == verifiedArchiveDirState) {
                checkArchiveNamesMatchExpected(expected)
                return
            }
        }
        verifiedArchiveDirState = null
        intentArchiveCensus = null
        val dirBefore = native.archiveDirectoryState()
        val found = mutableSetOf<String>()
        native.archiveNames { name ->
            val maxBytes = validateArchiveFileName(name)
            known(found.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 && found.add(name), "archive_mark_bounds")
            val actual = native.readSnapshot(name, true, maxBytes)
            try { known(expected[name] == actual.mark, "archive_mark_mismatch") } finally { actual.clear() }
        }
        known(found == expected.keys, "archive_set_mismatch")
        val dirAfter = native.archiveDirectoryState()
        if (dirBefore != null && dirBefore == dirAfter) verifiedArchiveDirState = dirAfter
    }

    private fun writeForced(name: String, archiveId: OperationId?, bytes: ByteArray) {
        val maximum = if (archiveId != null) MAX_CLIENT_ENTRY_BYTES + ENVELOPE_BYTES else maximumManifest + ENVELOPE_BYTES
        known(bytes.size in 1..maximum, "write_forced_bounds")
        assertContinuity()
        known(headAdmitted, "write_head_unadmitted")
        val beforeDigest = completeDigest()
        val sequence = requireNotNull(head).settledSequence(beforeDigest)
        known(name == (archiveId?.let(::archiveName) ?: MANIFEST), "write_target_name")
        val write = ClientJournalWrite.Single(sequence, beforeDigest, projectedDigest(archiveId, bytes), archiveId, bytes.copyOf())
        try {
            val ahead = ClientJournalWriteCodecV1.encode(write, maximum).useWiped { encoded ->
                native.writeNewFile(ClientJournalWriteCodecV1.FILE_NAME, encoded, maximumWriteAhead)
            }
            // Recheck the entire old cut and exact write-ahead bytes BEFORE advancing native authority.
            native.assertBase(); checkNames(writeAhead = true); requireWriteAhead(ahead)
            known(capturePreparedCut(write) == beforeDigest, "write_pre_digest")
            taskMutatedNative = true
            checkedKey()
            requireNotNull(head).prepare(sequence, beforeDigest, write.nextDigest)
            finishPreparedWrite(write, ahead, verifyCiphertextWithDecrypt = false)
        } finally { write.clear() }
    }

    private val maximumWriteAhead: Int
        get() = if (intents) {
            maximumManifest + ENVELOPE_BYTES + MAX_SEGMENT_ENVELOPE_BYTES + ClientJournalWriteCodecV1.MAX_COMPACT_HEADER_BYTES
        } else {
            maximumManifest + ENVELOPE_BYTES + ClientJournalWriteCodecV1.MAX_HEADER_BYTES
        }

    /** Only the explicit recovery action reaches this; ordinary opening never changes files. */
    private fun recoverPreparedWrite() {
        known(!headAdmitted && !recoveredWriteHead, "recover_state_invalid")
        val ahead = native.readSnapshot(ClientJournalWriteCodecV1.FILE_NAME, false, maximumWriteAhead)
        try {
            val write = ClientJournalWriteCodecV1.decode(
                ahead.bytes,
                maximumManifest + ENVELOPE_BYTES,
                if (intents) MAX_SEGMENT_ENVELOPE_BYTES else 0,
            )
            try {
                when (write) {
                    is ClientJournalWrite.Single -> {
                        writeMaximum(write)
                        requireNotNull(head).recoverPrepared(write.previousSequence, write.previousDigest, write.nextDigest)
                        finishPreparedWrite(write, ahead.mark)
                    }
                    is ClientJournalWrite.Compact -> {
                        known(intents, "recover_compact_not_intent")
                        requireNotNull(head).recoverPrepared(write.previousSequence, write.previousDigest, write.nextDigest)
                        finishPreparedCompaction(write, ahead.mark)
                    }
                    is ClientJournalWrite.Prune -> {
                        known(intents, "recover_prune_not_intent")
                        requireNotNull(head).recoverPrepared(write.previousSequence, write.previousDigest, write.nextDigest)
                        finishPreparedPrune(write, ahead.mark, prunedOperationIds = null)
                    }
                }
                recoveredWriteHead = true
            } finally { write.clear() }
        } finally { ahead.clear() }
    }

    private fun writeMaximum(write: ClientJournalWrite.Single): Int {
        val maximum = if (write.archiveId == null) maximumManifest + ENVELOPE_BYTES else {
            known(intents, "write_max_not_intent"); archiveName(write.archiveId); MAX_CLIENT_ENTRY_BYTES + ENVELOPE_BYTES
        }
        known(write.ciphertext.size in (ENVELOPE_BYTES + 1)..maximum, "write_cipher_bounds")
        return maximum
    }

    private fun projectedDigest(archiveId: OperationId?, ciphertext: ByteArray): String {
        val next = digest(ciphertext).useWiped(::encodeHex)
        if (archiveId == null) return completeDigest(manifestDigest = next)
        known(intents, "project_not_intent")
        val stamps = requireNotNull(archiveStamps)
        val name = archiveName(archiveId)
        known(name !in stamps && stamps.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1, "project_archive_conflict")
        return completeDigestWithArchiveDelta(
            manifestDigest = requireNotNull(manifestStamp).digest,
            addedName = name,
            addedDigest = next,
        )
    }

    private fun requireWriteAhead(expected: ClientJournalMark) {
        val actual = native.readSnapshot(ClientJournalWriteCodecV1.FILE_NAME, false, maximumWriteAhead)
        try { known(actual.mark == expected, "wal_stamp_mismatch") } finally { actual.clear() }
    }

    /** Census every file; the only accepted two-link entry is the exact archive/temporary pair. */
    private fun capturePreparedCut(write: ClientJournalWrite.Single, expectTargetPublished: Boolean = false): String {
        native.assertBase()
        val hasTemporary = native.exists(TEMPORARY)
        checkNames(pending = hasTemporary, writeAhead = true)
        val previousManifest = requireNotNull(manifestStamp)
        val manifest = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES)
        try {
            if (write.archiveId != null || manifest.mark.digest == previousManifest.digest) known(manifest.mark == previousManifest, "cut_manifest_stamp")
            if (manifest.mark != previousManifest) cachedCompleteDigest = null
            manifestStamp = manifest.mark
        } finally { manifest.clear() }
        if (intents) {
            val previous = archiveStamps
            val target = write.archiveId?.let(::archiveName)
            var reused = false
            if (headAdmitted && previous != null && verifiedArchiveDirState != null) {
                if (target == null || !expectTargetPublished) {
                    val currentDirState = native.archiveDirectoryState()
                    if (currentDirState != null && currentDirState == verifiedArchiveDirState) {
                        checkArchiveNamesMatchExpected(previous)
                        reused = true
                    }
                } else if (!hasTemporary && target !in previous && previous.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1) {
                    val dirBefore = native.archiveDirectoryState()
                    if (dirBefore != null && !native.archiveHasTwoLinks(target)) {
                        val targetActual = native.readSnapshot(target, true, MAX_CLIENT_ENTRY_BYTES + ENVELOPE_BYTES, allowTwoLinks = false)
                        try {
                            val seen = HashSet<String>(previous.size * 2 + 2)
                            native.archiveNames { name ->
                                validateArchiveFileName(name)
                                known((name in previous || name == target) && seen.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 && seen.add(name), "cut_fast_archive_name")
                            }
                            known(target in seen && seen.size == previous.size + 1, "cut_fast_archive_count")
                            val dirAfter = native.archiveDirectoryState()
                            previous[target] = targetActual.mark
                            clearArchiveDigestCache()
                            verifiedArchiveDirState = if (dirBefore == dirAfter) dirAfter else null
                            reused = true
                        } finally { targetActual.clear() }
                    }
                }
            }
            if (!reused) {
                verifiedArchiveDirState = null
                intentArchiveCensus = null
                val dirBefore = native.archiveDirectoryState()
                val observed = java.util.TreeMap<String, ClientJournalMark>()
                var segCount = 0
                native.archiveNames { name ->
                    val maxBytes = validateArchiveFileName(name)
                    known(observed.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 && name !in observed, "cut_archive_bounds")
                    val linked = native.archiveHasTwoLinks(name)
                    if (linked) known(hasTemporary && target == name && native.archiveLinkedWithTemporary(name), "cut_archive_link")
                    val actual = native.readSnapshot(name, true, maxBytes, allowTwoLinks = linked)
                    try {
                        if (previous != null && name != target) known(previous[name] == actual.mark, "cut_archive_stamp")
                        observed[name] = actual.mark
                        if (ClientArchiveSegmentCodecV2.isSegmentName(name)) segCount++
                    } finally { actual.clear() }
                }
                if (previous != null) known(previous.keys.filterNot { it == target }.toSet() == observed.keys.filterNot { it == target }.toSet(), "cut_archive_keys")
                archiveStamps = observed
                sealedSegmentFileCount = segCount
                clearArchiveDigestCache()
                val dirAfter = native.archiveDirectoryState()
                if (!hasTemporary && dirBefore != null && dirBefore == dirAfter) verifiedArchiveDirState = dirAfter
            }
        }
        checkedKey(); native.assertBase()
        return completeDigest()
    }

    /** Complete only the already native-fenced exact bytes; never retry a business command. */
    private fun finishPreparedWrite(
        write: ClientJournalWrite.Single,
        ahead: ClientJournalMark,
        verifyCiphertextWithDecrypt: Boolean = true,
    ) {
        val maximum = writeMaximum(write)
        requireWriteAhead(ahead)
        requireNotNull(head).requireCurrent(write.nextDigest)
        val purpose = write.archiveId?.let { "archive/" + it.value } ?: "manifest"
        checkedKey()
        if (verifyCiphertextWithDecrypt) {
            decrypt(write.ciphertext, purpose, maximum - ENVELOPE_BYTES).useWiped { }
        } else {
            // Normal in-memory write path: live hardware Cipher.doFinal just produced write.ciphertext;
            // validate envelope bounds/magic here and verify written file bytes against in-memory
            // ciphertext + SHA-256 below instead of paying a redundant TEE/DPAPI decrypt round-trip.
            known(write.ciphertext.size in (ENVELOPE_BYTES + 1)..maximum, "finish_envelope_bounds")
            known(ByteBuffer.wrap(write.ciphertext).int == ENVELOPE_MAGIC, "finish_envelope_magic")
        }
        val expectedCipherDigest = digest(write.ciphertext).useWiped(::encodeHex)
        val name = write.archiveId?.let(::archiveName) ?: MANIFEST
        val archive = write.archiveId != null
        when (capturePreparedCut(write)) {
            write.previousDigest -> {
                known(projectedDigest(write.archiveId, write.ciphertext) == write.nextDigest, "finish_projected_digest")
                native.publishPrepared(name, archive, write.ciphertext, maximum) {
                    requireWriteAhead(ahead)
                    known(capturePreparedCut(write) == write.previousDigest, "finish_pre_publish_digest")
                    requireNotNull(head).requireCurrent(write.nextDigest)
                }
                native.assertBase(); checkNames(writeAhead = true)
            }
            write.nextDigest -> native.removePublishedTemporary(name, archive, write.ciphertext, maximum) {
                requireNotNull(head).requireCurrent(write.nextDigest)
            }
            else -> error("client.journal.write-cut-unresolved")
        }
        // Force the actual target and affected directory entries, then hash the complete cut.
        val actual = native.readSnapshot(name, archive, maximum, force = true)
        try {
            known(
                actual.mark.digest == expectedCipherDigest && actual.bytes.contentEquals(write.ciphertext),
                "finish_readback_mismatch",
            )
        } finally { actual.clear() }
        native.syncDirectories(archive)
        known(capturePreparedCut(write, expectTargetPublished = true) == write.nextDigest, "finish_post_digest")
        requireWriteAhead(ahead)
        requireNotNull(head).finishPrepared(write.nextDigest)
        native.assertBase(); checkNames(writeAhead = true); requireWriteAhead(ahead)
        native.requireActive()
        native.removeWriteAhead()
        checkNames(); native.assertBase()
        requireNotNull(head).requireCurrent(completeDigest())
    }

    /** Complete a native-fenced archive prune write-ahead (normal commit or crash recovery). */
    private fun finishPreparedPrune(
        write: ClientJournalWrite.Prune,
        ahead: ClientJournalMark,
        prunedOperationIds: List<OperationId>?,
    ) {
        known(intents, "finish_prune_not_intent")
        requireWriteAhead(ahead)
        requireNotNull(head).requireCurrent(write.nextDigest)
        checkedKey()
        decrypt(write.manifestCiphertext, "manifest", maximumManifest).useWiped { }

        // Step A: Durably commit updated manifest BEFORE deleting pruned segment files.
        val currentManifest = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES)
        val manifestAlreadyUpdated = try { currentManifest.bytes.contentEquals(write.manifestCiphertext) } finally { currentManifest.clear() }
        if (!manifestAlreadyUpdated) {
            native.publishPrepared(MANIFEST, false, write.manifestCiphertext, maximumManifest + ENVELOPE_BYTES) {
                requireWriteAhead(ahead)
                requireNotNull(head).requireCurrent(write.nextDigest)
            }
        } else if (native.exists(TEMPORARY)) {
            native.removePublishedTemporary(MANIFEST, false, write.manifestCiphertext, maximumManifest + ENVELOPE_BYTES) {
                requireNotNull(head).requireCurrent(write.nextDigest)
            }
        }

        // Step B: Delete pruned sealed segment files and fsync archive directory.
        for (segName in write.prunedSegmentNames) {
            native.deleteArchiveIfPresent(segName)
        }
        native.syncDirectories(archive = true)

        // Step C: Force-read published manifest, refresh archive stamps/index, verify exact post-prune digest.
        val manifestForced = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES, force = true)
        val newManifestMark = try {
            known(manifestForced.bytes.contentEquals(write.manifestCiphertext), "prune_manifest_readback")
            manifestForced.mark
        } finally { manifestForced.clear() }
        native.syncDirectories(archive = true)
        native.assertBase(); checkNames(writeAhead = true)
        manifestStamp = newManifestMark

        val previous = archiveStamps
        val dirBefore = native.archiveDirectoryState()
        if (headAdmitted && previous != null) {
            for (segName in write.prunedSegmentNames) previous.remove(segName)
            checkArchiveNamesMatchExpected(previous)
            val segIndex = sealedArchiveIndex
            if (segIndex != null) {
                if (prunedOperationIds != null) {
                    for (opId in prunedOperationIds) segIndex.remove(opId)
                } else {
                    val removedSet = write.prunedSegmentNames.toHashSet()
                    segIndex.entries.removeAll { it.value in removedSet }
                }
            }
            sealedSegmentFileCount = previous.keys.count(ClientArchiveSegmentCodecV2::isSegmentName)
        } else {
            val observed = java.util.TreeMap<String, ClientJournalMark>()
            var segCount = 0
            native.archiveNames { name ->
                val maxBytes = validateArchiveFileName(name)
                known(observed.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 && name !in observed, "prune_archive_bounds")
                val snap = native.readSnapshot(name, true, maxBytes)
                try {
                    observed[name] = snap.mark
                    if (ClientArchiveSegmentCodecV2.isSegmentName(name)) segCount++
                } finally { snap.clear() }
            }
            archiveStamps = observed
            sealedSegmentFileCount = segCount
            sealedArchiveIndex = null
        }
        clearArchiveDigestCache()
        val dirAfter = native.archiveDirectoryState()
        verifiedArchiveDirState = if (dirBefore != null && dirBefore == dirAfter) dirAfter else null
        checkedKey(); native.assertBase()
        known(completeDigest() == write.nextDigest, "prune_post_digest")

        // Step D: Prune old anti-rollback head and remove write-ahead.
        requireWriteAhead(ahead)
        requireNotNull(head).finishPrepared(write.nextDigest)
        native.assertBase(); checkNames(writeAhead = true); requireWriteAhead(ahead)
        native.requireActive()
        native.removeWriteAhead()
        checkNames(); native.assertBase()
        requireNotNull(head).requireCurrent(completeDigest())
    }

    /** Complete a native-fenced archive compaction write-ahead (normal commit or crash recovery). */
    private fun finishPreparedCompaction(write: ClientJournalWrite.Compact, ahead: ClientJournalMark) {
        known(intents, "finish_compact_not_intent")
        requireWriteAhead(ahead)
        requireNotNull(head).requireCurrent(write.nextDigest)
        checkedKey()
        val compactedIds = write.compactedNames.map(::archiveId)
        decrypt(write.segmentCiphertext, "archive-segment/" + write.segmentName, ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES).useWiped { plain ->
            val parsed = ClientArchiveSegmentCodecV2.readIndex(plain, ClientArchiveSegmentCodecV2.parseSegmentIndex(write.segmentName))
            known(parsed.operationIds == compactedIds, "compact_seg_ops_mismatch")
        }
        decrypt(write.manifestCiphertext, "manifest", maximumManifest).useWiped { }

        // Step A: Ensure sealed segment is durably published without replacement.
        if (!native.archiveExists(write.segmentName)) {
            native.publishPrepared(write.segmentName, true, write.segmentCiphertext, MAX_SEGMENT_ENVELOPE_BYTES) {
                requireWriteAhead(ahead)
                requireNotNull(head).requireCurrent(write.nextDigest)
            }
        } else {
            val linked = native.archiveHasTwoLinks(write.segmentName)
            val segSnap = native.readSnapshot(write.segmentName, true, MAX_SEGMENT_ENVELOPE_BYTES, allowTwoLinks = linked)
            try { known(segSnap.bytes.contentEquals(write.segmentCiphertext), "compact_seg_existing_mismatch") } finally { segSnap.clear() }
            if (linked) {
                native.removePublishedTemporary(write.segmentName, true, write.segmentCiphertext, MAX_SEGMENT_ENVELOPE_BYTES) {
                    requireNotNull(head).requireCurrent(write.nextDigest)
                }
            }
        }

        // Step B: Ensure manifest is durably replaced.
        val currentManifest = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES)
        val manifestAlreadyUpdated = try { currentManifest.bytes.contentEquals(write.manifestCiphertext) } finally { currentManifest.clear() }
        if (!manifestAlreadyUpdated) {
            native.publishPrepared(MANIFEST, false, write.manifestCiphertext, maximumManifest + ENVELOPE_BYTES) {
                requireWriteAhead(ahead)
                requireNotNull(head).requireCurrent(write.nextDigest)
            }
        } else if (native.exists(TEMPORARY)) {
            native.removePublishedTemporary(MANIFEST, false, write.manifestCiphertext, maximumManifest + ENVELOPE_BYTES) {
                requireNotNull(head).requireCurrent(write.nextDigest)
            }
        }

        // Step C: Remove each compacted loose archive file and fsync archive directory.
        for (looseName in write.compactedNames) {
            native.deleteArchiveIfPresent(looseName)
        }
        native.syncDirectories(archive = true)

        // Step D: Force-read published artifacts, refresh stamps/index, verify exact post-compaction digest.
        val segForced = native.readSnapshot(write.segmentName, true, MAX_SEGMENT_ENVELOPE_BYTES, force = true)
        val segMark = try {
            known(segForced.bytes.contentEquals(write.segmentCiphertext), "compact_seg_readback")
            segForced.mark
        } finally { segForced.clear() }
        val manifestForced = native.readSnapshot(MANIFEST, false, maximumManifest + ENVELOPE_BYTES, force = true)
        val newManifestMark = try {
            known(manifestForced.bytes.contentEquals(write.manifestCiphertext), "compact_manifest_readback")
            manifestForced.mark
        } finally { manifestForced.clear() }
        native.syncDirectories(archive = true)
        native.assertBase(); checkNames(writeAhead = true)
        manifestStamp = newManifestMark

        val previous = archiveStamps
        val dirBefore = native.archiveDirectoryState()
        if (headAdmitted && previous != null) {
            for (looseName in write.compactedNames) previous.remove(looseName)
            previous[write.segmentName] = segMark
            checkArchiveNamesMatchExpected(previous)
            val segIndex = sealedArchiveIndex
            if (segIndex != null) {
                for (opId in compactedIds) segIndex[opId] = write.segmentName
            }
            sealedSegmentFileCount = previous.keys.count(ClientArchiveSegmentCodecV2::isSegmentName)
        } else {
            val observed = java.util.TreeMap<String, ClientJournalMark>()
            var segCount = 0
            native.archiveNames { name ->
                val maxBytes = validateArchiveFileName(name)
                known(observed.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 && name !in observed, "compact_archive_bounds")
                val snap = native.readSnapshot(name, true, maxBytes)
                try {
                    observed[name] = snap.mark
                    if (ClientArchiveSegmentCodecV2.isSegmentName(name)) segCount++
                } finally { snap.clear() }
            }
            archiveStamps = observed
            sealedSegmentFileCount = segCount
            sealedArchiveIndex = null
        }
        clearArchiveDigestCache()
        val dirAfter = native.archiveDirectoryState()
        verifiedArchiveDirState = if (dirBefore != null && dirBefore == dirAfter) dirAfter else null
        checkedKey(); native.assertBase()
        known(completeDigest() == write.nextDigest, "compact_post_digest")

        // Step E: Prune old anti-rollback head and remove write-ahead.
        requireWriteAhead(ahead)
        requireNotNull(head).finishPrepared(write.nextDigest)
        native.assertBase(); checkNames(writeAhead = true); requireWriteAhead(ahead)
        native.requireActive()
        native.removeWriteAhead()
        checkNames(); native.assertBase()
        requireNotNull(head).requireCurrent(completeDigest())
    }

    private fun encrypt(plaintext: ByteArray, purpose: String, checked: Boolean = true): ByteArray {
        if (checked) checkedKey() else inspectDataKey()
        val (nonce, ciphertext) = try {
            aad(purpose).useWiped { native.encrypt(alias, it, plaintext) }
        } catch (failure: Throwable) {
            keyWitnessVerifiedSinceError = false
            throw failure
        }
        try {
            known(nonce.size == 12 && ciphertext.size == plaintext.size + 16, "encrypt_envelope_size")
            val encoded = ByteBuffer.allocate(ENVELOPE_BYTES + plaintext.size).putInt(ENVELOPE_MAGIC).put(nonce).put(ciphertext).array()
            try {
                if (checked) { checkedKey(); native.assertBase() }
                return encoded
            } catch (failure: Throwable) { encoded.fill(0); throw failure }
        } finally { nonce.fill(0); ciphertext.fill(0) }
    }

    private fun decrypt(encrypted: ByteArray, purpose: String, maximum: Int): ByteArray {
        known(encrypted.size in (ENVELOPE_BYTES + 1)..(maximum + ENVELOPE_BYTES), "decrypt_size_bounds")
        val input = ByteBuffer.wrap(encrypted)
        known(input.int == ENVELOPE_MAGIC, "decrypt_magic")
        val nonce = ByteArray(12)
        try {
            input.get(nonce)
            val ciphertext = encrypted.copyOfRange(16, encrypted.size)
            try {
                val plain = try {
                    aad(purpose).useWiped { native.decrypt(alias, nonce, ciphertext, it) }
                } catch (failure: Throwable) {
                    keyWitnessVerifiedSinceError = false
                    throw failure
                }
                try { known(plain.size in 1..maximum, "decrypt_plain_bounds"); return plain } catch (failure: Throwable) { plain.fill(0); throw failure }
            } finally { ciphertext.fill(0) }
        } finally { nonce.fill(0) }
    }

    /**
     * Verifies the same original data key: single key in its namespace with unchanged policy.
     * Decrypts [keyWitness] on open (`force = true`) and after any crypto/key error, avoiding
     * redundant TEE/DPAPI round-trips before and after every routine write where live hardware
     * `Cipher.doFinal` already proves active key custody.
     */
    private fun checkedKey(force: Boolean = false) {
        if (!force && insideOwnedTask && keyVerifiedInCurrentTask) {
            work.requireActive()
            return
        }
        try {
            inspectDataKey()
            if (force || !keyWitnessVerifiedSinceError) {
                decrypt(requireNotNull(keyWitness), "manifest", maximumManifest).useWiped { plain ->
                    digest(plain).useWiped { known(MessageDigest.isEqual(it, requireNotNull(keyWitnessDigest)), "key_witness_mismatch") }
                }
                keyWitnessVerifiedSinceError = true
            }
        } catch (failure: Throwable) {
            keyWitnessVerifiedSinceError = false
            throw failure
        }
        work.requireActive()
        if (insideOwnedTask) keyVerifiedInCurrentTask = true
    }

    private fun inspectDataKey() {
        work.requireActive()
        val names = native.keyNames(binding.keyAliasNamespace + journalId.value + "/")
        known(names == listOf(alias) && native.keyExists(alias), "key_namespace_mismatch")
        val security = native.inspectKey(alias, protection)
        known(keySecurity == null || keySecurity == security, "key_security_changed")
        keySecurity = security
        work.requireActive()
    }

    private fun aad(purpose: String): ByteArray {
        val out = ByteBuffer.allocate(8192)
        try {
            fun text(value: String) { value.encodeToByteArray(throwOnInvalidSequence = true).useWiped { out.putInt(it.size); out.put(it) } }
            text(binding.aeadDomain)
            text(deviceOwner.scope.organizationId.value); text(deviceOwner.scope.companyId.value)
            text(deviceOwner.scope.branchId.value); text(deviceOwner.deviceId.value)
            out.putInt(when (kind) { ClientJournalKind.CREDENTIALS -> 1; ClientJournalKind.INTENTS -> 2; ClientJournalKind.ACTOR_ALLOCATIONS -> 3; ClientJournalKind.READ_VIEWS_V1 -> 4 })
            text(actorId?.value.orEmpty()); text(journalId.value); text(keyId.value)
            binding.employeeEnrollmentCommitment?.let(::text)
            binding.pairedDeviceEnrollmentCommitment?.let(::text)
            binding.pairedActorEnrollmentCommitment?.let(::text)
            out.putInt(when (protection) {
                SelfOwnedKeyProtectionV1.OS_ISOLATED -> 1
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE -> 2
                SelfOwnedKeyProtectionV1.STRONGBOX -> 3
            })
            native.writeAadFacts(::text, { out.putInt(it) }, { out.putLong(it) })
            text(purpose)
            return out.array().copyOf(out.position())
        } finally { out.array().fill(0) }
    }

    /** Only invoked by watched owned disposal/close. Unknown close is NEVER retried. */
    fun closeNative() {
        work.prepareNativeClose()
        if (phase == Phase.CLOSED) return
        if (phase == Phase.CLOSE_STARTED) { work.nativeClosureUnknown(); error("client.journal.close-unknown") }
        phase = Phase.CLOSE_STARTED
        try {
            check(readViewStore?.nativeResourcesClosed != false) { "client.read-views.close-unconfirmed" }
            native.release()
            keyWitness?.fill(0); keyWitnessDigest?.fill(0)
            keyWitness = null; keyWitnessDigest = null; keySecurity = null
            keyWitnessVerifiedSinceError = false
            insideOwnedTask = false; keyVerifiedInCurrentTask = false; taskMutatedNative = false
            head = null; headAdmitted = false; recoveredWriteHead = false
            manifestStamp = null; archiveStamps = null
            sealedArchiveIndex = null; sealedSegmentFileCount = 0
            verifiedArchiveDirState = null; intentArchiveCensus = null
            clearArchiveDigestCache()
            phase = Phase.CLOSED
        } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
    }

    private fun validateArchiveFileName(name: String): Int =
        if (ClientArchiveSegmentCodecV2.isSegmentName(name)) {
            MAX_SEGMENT_ENVELOPE_BYTES
        } else {
            archiveId(name)
            MAX_CLIENT_ENTRY_BYTES + ENVELOPE_BYTES
        }

    private fun archiveName(id: OperationId): String {
        known(CLIENT_JOURNAL_UUID_V1.matches(id.value), "archive_id_format")
        return id.value + ".v1.enc"
    }
    private fun archiveId(name: String): OperationId {
        known(name.length == 43 && name.endsWith(".v1.enc"), "archive_name_format")
        val id = name.removeSuffix(".v1.enc")
        known(CLIENT_JOURNAL_UUID_V1.matches(id), "archive_name_uuid")
        return OperationId(id)
    }
    protected fun known(value: Boolean, reason: String = "check_failed") {
        check(value) { "client.journal.unavailable:$reason" }
    }

    companion object {
        const val LOCK = "client.lock"
        const val MANIFEST = "active.v1.enc"
        const val ARCHIVE = "archive"
        const val TEMPORARY = "write.pending"
        const val ENVELOPE_BYTES = 32 // explicit magic + 12-byte provider IV + 16-byte GCM tag
        const val ENVELOPE_MAGIC = 0x41434a31
        const val MAX_SEGMENT_ENVELOPE_BYTES = ClientArchiveSegmentCodecV2.MAX_SEGMENT_PLAIN_BYTES + ENVELOPE_BYTES
        fun digest(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
    }
}

internal val CLIENT_JOURNAL_UUID_V1 = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

internal const val MAX_PAIRED_ACTOR_ALLOCATION_BYTES: Int = 128 * 1024

/** Bounded retained-mark engineering profile; full census refuses excess, nothing is pruned. */
internal const val CLIENT_JOURNAL_MAX_ARCHIVES_V1: Int = 65_536
