package com.ukkera.pos.database

import androidx.room3.Room
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.SecureRandom
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

/**
 * STAGED / NOT COMPILED / NOT RUN. These are callable integration harness entries, NOT
 * production entrypoints or a standalone native installer. A different agent must review
 * and the lead must admit a bounded run before any entry is invoked. No provider/runner
 * implementing native custody, root installation, UI, LAN, or supervision is supplied.
 *
 * Compile in a separately admitted core:database friend/source harness context: production
 * Room construction and LocalMasterSecurity construction are internal. Do not make them
 * public, change build files, use reflection, seed DAOs, or replace generated Room schema.
 *
 * Non-suspending entries start clean runBlocking contexts rather than inherit a caller's
 * borrowed Room connection. Only initializer calls run: there is no financial kernel,
 * active-master runtime, authenticated peer, accepting provisioning authority or fake central.
 */
internal object BootstrapFreshRoomWiring {
    /**
     * Explicit ABSENT input, not a fake accepting native implementation. It exercises only
     * the real consumer's no-evidence refusal; neither native readers nor crypto are qualified.
     * All full BF-INS-001 clauses/platforms and default-credential/UI/financial checks remain.
     */
    internal fun emptyInputBoundary(
        frozen: FrozenBootstrapInputs,
        evidence: BootstrapRunEvidence?,
    ): BootstrapHarnessResult {
        if (evidence == null) return BootstrapHarnessResult.blocked("REVIEWED_RUN_ADMISSION_MISSING")
        return runBlocking {
            val context = InstalledOfflineInstallationContext.verifyInstalled(AbsentInstallationInput)
            try {
                BootstrapHarnessResult.observed(evidence, listOf(observation(frozen,
                    "BFW-EMPTY-CONSUMER", "BF-INS-001-OBS-003", listOf("BF-INS-001-ACT-001"),
                    context == null, "EMPTY_INPUT_CONTEXT_ABSENCE_ONLY")), "COMPONENT_ONLY_NO_NATIVE_READER")
            } finally { context?.retire() }
        }
    }

    /** One real initial protected Room receipt and independent subsequent initializer lookup. */
    internal fun firstInstallationReceipt(
        frozen: FrozenBootstrapInputs,
        binding: BootstrapNativeBinding?,
    ): BootstrapHarnessResult = inFreshRoom(frozen, binding, "FIRST_RECEIPT") { initializer, context, inputs, observations ->
        val first = activate(frozen, inputs, initializer)
        val installed = first as? LocalBranchInstallationResult.Installed
        if (installed == null) {
            observations += observation(frozen, "BFW-FIRST-RECEIPT", "BF-INS-002-OBS-001", firstInstallActions,
                false, "INITIALIZATION_${installationCode(first)}")
        } else {
            val recovered = initializer.lookup(inputs.definition)
            if (recovered == LocalBranchInstallationResult.StorageUncertain) throw UncertainBootstrapStorage()
            val retained = recovered as? LocalBranchInstallationResult.Installed
            observations += observation(frozen, "BFW-FIRST-RECEIPT", "BF-INS-002-OBS-001", firstInstallActions,
                installed.record.request == context.approvedRequest &&
                    installed.record.request.identity == inputs.definition.identity &&
                    retained != null && sameReceipt(installed.record, retained.record),
                "FIRST_RECEIPT_AND_COMMITTED_LOOKUP_ONLY")
        }
    }

    /**
     * Two bounded slices of the unchanged BF-INS-005 action. The first result is withheld at
     * the HARNESS return boundary; that is NOT a real dropped LAN/UI reply or process restart.
     * A barrier releases two same-definition retries; no sleep-based fault claim is made.
     * A refusal is retained as inconclusive for this slice, not automatically counted passed.
     */
    internal fun initialReceiptRecovery(
        frozen: FrozenBootstrapInputs,
        binding: BootstrapNativeBinding?,
    ): BootstrapHarnessResult = inFreshRoom(frozen, binding, "RECEIPT_RECOVERY") { initializer, _, inputs, observations ->
        val first = activate(frozen, inputs, initializer)
        val original = (first as? LocalBranchInstallationResult.Installed)?.record
            ?: throw BootstrapPreparationFailure("INITIAL_RECEIPT_NOT_OBTAINED_${installationCode(first)}")
        // Retain the initial result privately as the comparison anchor; do not deliver it to
        // a simulated client or generate a new operation/installation identity.
        val lookup = initializer.lookup(inputs.definition)
        if (lookup == LocalBranchInstallationResult.StorageUncertain) throw UncertainBootstrapStorage()
        val recovered = (lookup as? LocalBranchInstallationResult.Installed)?.record
        observations += observation(frozen, "BFW-RECEIPT-LOOKUP", "BF-INS-005-OBS-001", retryActions,
            recovered != null && sameReceipt(original, recovered), "SAME_OWNER_LOOKUP_AFTER_HARNESS_REPLY_WITHHOLD")
        if (recovered == null) return@inFreshRoom

        val attempts = coroutineScope {
            val ready = Channel<Unit>(2) // Two attempts are frozen in ACT-001; not a capacity claim.
            val release = CompletableDeferred<Unit>()
            try {
                val workers = List(2) {
                    async(Dispatchers.Default) {
                        ready.send(Unit)
                        release.await()
                        activate(frozen, inputs, initializer)
                    }
                }
                repeat(2) { ready.receive() }
                release.complete(Unit)
                workers.awaitAll()
            } finally { ready.close() }
        }
        val successes = attempts.filterIsInstance<LocalBranchInstallationResult.Installed>()
        observations += when {
            successes.any { !sameReceipt(original, it.record) } ->
                observation(frozen, "BFW-CONCURRENT-RECEIPTS", "BF-INS-005-OBS-001", retryActions,
                    false, "CONCURRENT_RETURNED_RECEIPT_CHANGED")
            successes.size == attempts.size ->
                observation(frozen, "BFW-CONCURRENT-RECEIPTS", "BF-INS-005-OBS-001", retryActions,
                    true, "TWO_RETURNED_RECEIPTS_RETAIN_ORIGINAL_COMMITMENTS")
            else -> BootstrapSliceObservation(frozen.anchor("BF-INS-005-OBS-001", retryActions),
                "BFW-CONCURRENT-RECEIPTS", BootstrapSliceOutcome.INCONCLUSIVE,
                "REFUSAL_RETAINS_REAUTHENTICATION_NO_EFFECTS_AND_RESTART_OBLIGATIONS")
        }
        // This does not count global accounts/assignments/openings or prove O-01 for denials.
        // Those clauses and the changed-target/replayed-proof actions remain NOT_RUN.
    }

    /**
     * Uses supplied actual raw-artifact/native-reader bindings, never manufactures a trusted
     * artifact, root pin, invalid variant or approved schema. F-PKG/BF-A01 are presently absent.
     * An admitted positive control must form a context first. Null from the negative factory
     * exposes no exact rejection reason, so this checks refusal only, not actionable UI/errors.
     */
    internal fun rejectedArtifactContext(
        frozen: FrozenBootstrapInputs,
        binding: BootstrapRejectedArtifactBinding?,
    ): BootstrapHarnessResult {
        if (binding == null) return BootstrapHarnessResult.blocked("APPROVED_RAW_ARTIFACT_BINDINGS_MISSING")
        return runBlocking {
            var control: InstalledOfflineInstallationContext? = null
            var rejected: InstalledOfflineInstallationContext? = null
            try {
                control = InstalledOfflineInstallationContext.verifyInstalled(binding.validControlOwner)
                if (control == null) {
                    requestRetirement(binding.retirement, LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                    return@runBlocking BootstrapHarnessResult.setupFailure(binding.evidence,
                        "VALID_CONTROL_CONTEXT_NOT_OBTAINED", nativeReapRequired = true)
                }
                frozen.targetIdentityProblem(binding.branchAlias, binding.firstAccountAlias,
                    control.approvedRequest.identity)?.let { problem ->
                    return@runBlocking BootstrapHarnessResult.setupFailure(binding.evidence,
                        "VALID_CONTROL_$problem", nativeReapRequired = true)
                }
                control.retire()
                rejected = InstalledOfflineInstallationContext.verifyInstalled(binding.rejectedOwner)
                BootstrapHarnessResult.observed(binding.evidence, listOf(observation(frozen,
                    "BFW-REJECTED-CONTEXT", "BF-INS-003-OBS-001", listOf("BF-INS-003-ACT-001"),
                    rejected == null, "DECLARED_${binding.variant.name}_CONTEXT_REFUSAL_ONLY")),
                    "NO_ROOM_UI_EXISTING_TARGET_OR_NATIVE_ACCEPTANCE", nativeReapRequired = true)
            } catch (cancelled: CancellationException) {
                requestRetirement(binding.retirement, LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                throw cancelled
            } catch (_: Exception) {
                requestRetirement(binding.retirement, LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                BootstrapHarnessResult.setupFailure(binding.evidence,
                    "ARTIFACT_CONSUMER_EXCEPTION_RETAIN_FAILURE", nativeReapRequired = true)
            } finally {
                rejected?.retire()
                control?.retire()
                // This latch is not OS process reaping, key erasure or custody release.
            }
        }
    }

    private fun inFreshRoom(
        frozen: FrozenBootstrapInputs,
        binding: BootstrapNativeBinding?,
        entry: String,
        body: suspend (LocalBranchInitializer, InstalledOfflineInstallationContext, BootstrapNativeBinding,
            MutableList<BootstrapSliceObservation>) -> Unit,
    ): BootstrapHarnessResult {
        if (binding == null) return BootstrapHarnessResult.blocked("APPROVED_NATIVE_ROOM_BINDINGS_MISSING")
        frozen.targetProblem(binding.branchAlias, binding.firstAccountAlias, binding.definition)?.let {
            return BootstrapHarnessResult.setupFailure(binding.evidence, it, nativeReapRequired = true)
        }
        if (!absentPrivateDatabasePath(binding.databasePath)) return BootstrapHarnessResult.setupFailure(
            binding.evidence, "ISOLATED_ABSENT_DATABASE_PATH_REQUIRED_NO_RESET", nativeReapRequired = true)
        return runBlocking {
            var context: InstalledOfflineInstallationContext? = null
            var database: MasterRoomDatabase? = null
            val observations = mutableListOf<BootstrapSliceObservation>()
            try {
                val current = InstalledOfflineInstallationContext.verifyInstalled(binding.owner)
                    ?: throw BootstrapPreparationFailure("INSTALLED_CONTEXT_NOT_OBTAINED")
                context = current
                if (!current.matchesDefinition(binding.definition)) {
                    throw BootstrapPreparationFailure("APPROVED_DEFINITION_NOT_MATCHED")
                }
                // Actual production durable builder, generated Room schema and security owner.
                // No raw SQL/DAO, handwritten schema, seed, in-memory or alternate store exists here.
                val room = buildMasterRoom(Room.databaseBuilder<MasterRoomDatabase>(
                    binding.databasePath.toString(), MasterRoomConstructor::initialize))
                database = room
                val random = SecureRandom()
                val security = LocalMasterSecurity(room, current.scope, LocalMasterSecurityDependencies(
                    protection = current.protection,
                    storageKey = current.storageKey,
                    passwords = current.passwords,
                    pepperReference = current.pepperReference,
                    entropy = LocalAuthenticationEntropy { random.nextBytes(it) },
                    environment = current.environment,
                    // Intentionally unavailable: this harness does not fake an authenticated
                    // physical client, or claim branch login/financial requests were tested.
                    peers = LocalAuthenticatedPeerSource { null },
                    maximumConcurrentAuthentication = binding.maximumConcurrentAuthentication,
                    provisioning = UnavailableLocalProvisioningAuthority,
                ))
                val initializer = security.createOfflineBranchInitializer(current)
                when (initializer.lookup(binding.definition)) {
                    LocalBranchInstallationResult.NotRecorded -> Unit
                    LocalBranchInstallationResult.StorageUncertain -> throw UncertainBootstrapStorage()
                    else -> throw BootstrapPreparationFailure("AUTHORIZED_EMPTY_FOOTPRINT_NOT_ESTABLISHED")
                }
                // Empty SQL alone is not fresh native origin; that remains the owner's separate
                // qualified binding. Initial lookup is fixture setup and earns no case credit.
                body(initializer, current, binding, observations)
                room.close() // Only a normal returned path; the external supervisor must bound this.
                database = null
                BootstrapHarnessResult.observed(binding.evidence, observations,
                    "${entry}_COMPONENT_ONLY_NO_APP_NATIVE_BUSINESS_ACCEPTANCE", nativeReapRequired = true)
            } catch (cancelled: CancellationException) {
                requestRetirement(binding.retirement, LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                throw cancelled
            } catch (_: UncertainBootstrapStorage) {
                requestRetirement(binding.retirement, LocalMasterRetirementReason.STORAGE_UNCERTAIN)
                BootstrapHarnessResult.setupFailure(binding.evidence,
                    "STORAGE_UNCERTAIN_NO_RETRY_CLOSE_OR_REUSE", nativeReapRequired = true, prior = observations)
            } catch (failure: BootstrapPreparationFailure) {
                requestRetirement(binding.retirement, LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                BootstrapHarnessResult.setupFailure(binding.evidence, failure.code,
                    nativeReapRequired = true, prior = observations)
            } catch (_: Exception) {
                requestRetirement(binding.retirement, LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                BootstrapHarnessResult.setupFailure(binding.evidence,
                    "UNEXPECTED_FAILURE_NO_RETRY_CLOSE_OR_REUSE", nativeReapRequired = true, prior = observations)
            } finally {
                context?.retire()
                // Intentionally do NOT close an uncertain/failed pool, delete data, release
                // custody, or start a replacement. The real supervisor must reap this process.
                // A non-null database variable is not permission to perform any cleanup IO.
                @Suppress("UNUSED_VARIABLE") val uncertainPoolRetainedForProcessReap = database
            }
        }
    }

    private suspend fun activate(frozen: FrozenBootstrapInputs, binding: BootstrapNativeBinding,
        initializer: LocalBranchInitializer): LocalBranchInstallationResult {
        val password = frozen.activationPassword(binding.branchAlias, binding.firstAccountAlias)
        return try {
            initializer.initialize(binding.definition, password).also {
                if (it == LocalBranchInstallationResult.StorageUncertain) throw UncertainBootstrapStorage()
            }
        } finally { password.fill('\u0000') }
    }

    private fun absentPrivateDatabasePath(path: Path): Boolean {
        if (!path.isAbsolute || path.normalize() != path || path.parent == null ||
            path.fileName.toString() == ":memory:" || Files.exists(path, LinkOption.NOFOLLOW_LINKS) ||
            !Files.isDirectory(path.parent, LinkOption.NOFOLLOW_LINKS)) return false
        var current: Path? = path
        while (current != null) {
            if (Files.isSymbolicLink(current)) return false
            current = current.parent
        }
        // No creation, deletion, OS ACL, native freshness or exclusive-lock claim here.
        return true
    }

    private fun sameReceipt(left: LocalBranchInstallationRecord, right: LocalBranchInstallationRecord): Boolean =
        left.request == right.request && left.issuerContextId == right.issuerContextId &&
            left.installedAt == right.installedAt && left.accountDigest == right.accountDigest &&
            left.policyDigest == right.policyDigest && left.configurationDigest == right.configurationDigest &&
            left.admissionDigest == right.admissionDigest && left.accountThrottleDigest == right.accountThrottleDigest &&
            left.deviceThrottleDigest == right.deviceThrottleDigest && left.recoveryStateDigest == right.recoveryStateDigest &&
            left.genesis == right.genesis

    private fun observation(frozen: FrozenBootstrapInputs, slice: String, assertion: String,
        actions: List<String>, supported: Boolean, code: String): BootstrapSliceObservation =
        BootstrapSliceObservation(frozen.anchor(assertion, actions), slice,
            if (supported) BootstrapSliceOutcome.SUPPORTED_PARTIAL else BootstrapSliceOutcome.FAILED_PARTIAL, code)

    private fun installationCode(result: LocalBranchInstallationResult): String = when (result) {
        is LocalBranchInstallationResult.Installed -> "INSTALLED"
        LocalBranchInstallationResult.NotRecorded -> "NOT_RECORDED"
        LocalBranchInstallationResult.Denied -> "DENIED"
        LocalBranchInstallationResult.Unavailable -> "UNAVAILABLE"
        LocalBranchInstallationResult.StorageUncertain -> "STORAGE_UNCERTAIN"
        LocalBranchInstallationResult.Busy -> "BUSY"
    }

    private fun requestRetirement(retirement: LocalMasterRetirement, reason: LocalMasterRetirementReason) {
        try { retirement.retire(reason) } catch (_: Exception) { /* Still requires real OS reaping. */ }
    }

    private val firstInstallActions = listOf("BF-INS-002-ACT-001", "BF-INS-002-ACT-002", "BF-INS-002-ACT-003")
    private val retryActions = listOf("BF-INS-005-ACT-001")
}

private class BootstrapPreparationFailure(val code: String) : IllegalStateException("Bootstrap preparation failed")
private class UncertainBootstrapStorage : IllegalStateException("Bootstrap storage uncertain")

/** Explicit all-absent F-EMPTY consumer input. It can never sign, admit or qualify anything. */
private object AbsentInstallationInput : OfflineInstallationNativeOwner {
    override val storage: DeviceProtectedLocalStorage = UnavailableDeviceProtectedLocalStorage
    override val pepper: DeviceProtectedPepper = UnavailableDeviceProtectedPepper
    override suspend fun readInstalledEvidence(): OfflineInstallationInstalledEvidence? = null
    override fun observe(): OfflineInstallationNativeObservation? = null
    override suspend fun approveNamedHuman(humanId: DomainId, humanKeyId: DomainId, humanSessionId: DomainId,
        request: LocalBranchInstallationRequest, message: ByteArray): ByteArray? = null
    override suspend fun proveDevicePossession(deviceId: DomainId, deviceKeyId: DomainId,
        request: LocalBranchInstallationRequest, message: ByteArray): ByteArray? = null
    override suspend fun proveCustody(custodyKeyId: DomainId, custodyLeaseId: DomainId,
        request: LocalBranchInstallationRequest, protectionProbeDigest: PayloadDigest, message: ByteArray): ByteArray? = null
}
