package com.ukkera.pos.app.gateway

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.ukkera.pos.android.files.AndroidNativeFiles
import com.ukkera.pos.security.AndroidNativeApplicationMetadata
import com.ukkera.pos.security.AndroidNativeKeyPolicy
import com.ukkera.pos.security.AndroidNativeKeySecurity
import com.ukkera.pos.security.AndroidNativeStorageVolume
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.AndroidEmployeeClientCustody
import com.ukkera.pos.sales.store.LocalPhysicalExternalCustody
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.NativeEmployeeJournalAllocation
import com.ukkera.pos.security.PairedDeviceCredentialJournalCustody
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.types.DomainId
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Retained Android CLIENT journal custody, separate from the branch-master owner. Closing a
 * journal view cannot close Room, change the desired master role or stop the branch service.
 *
 * Acquisition is confined to actual original/employee/paired-device service/native bindings. Original remains
 * first-actor-only; an employee gets only a separately authorized intent namespace. First
 * enrollment and existing-only reopening are explicit different actions.
 * No public scalar/path/key constructor, missing-journal recreation or restored-token login.
 * Additional-device enrollment consumes its exact protected approved target, not a cohost binding.
 * Its distinct allocation-metadata journal admits actors only through actual fresh Master Current.
 */
public class AndroidLocalClientJournalOwner private constructor(
    private val file: AndroidClientJournalFile,
) {
    public val credentialJournal: LocalClientCredentialJournal? =
        if (file.kind == ClientJournalKind.CREDENTIALS)
            AndroidEncryptedClientCredentialJournal.fromExisting(file) else null
    public val intentJournal: LocalClientIntentJournal? =
        if (file.kind == ClientJournalKind.INTENTS)
            AndroidEncryptedClientIntentJournal.fromExisting(file) else null
    internal val actorAllocationJournal: PairedDeviceActorAllocationJournal? =
        if (file.kind == ClientJournalKind.ACTOR_ALLOCATIONS)
            PairedDeviceActorAllocationJournal.fromExisting(file, checkNotNull(file.pairedDeviceAllocationCustody)) else null

    /** Shared paired-ledger/actor facet of THIS successful owner (no constructor of its own). */
    internal val paired: PairedClientJournalOwner = object : PairedClientJournalOwner {
        override val intentJournal: LocalClientIntentJournal? get() = this@AndroidLocalClientJournalOwner.intentJournal
        override val actorAllocationJournal: PairedDeviceActorAllocationJournal?
            get() = this@AndroidLocalClientJournalOwner.actorAllocationJournal
        override fun isCurrent(): Boolean = this@AndroidLocalClientJournalOwner.isCurrent()
        override fun capturePhysical(journal: LocalClientIntentJournal): LocalPhysicalExternalCustody? =
            if (!ownsPairedPhysical(journal) || !isCurrent()) null else loans.capture()
        override suspend fun recheckPhysical(journal: LocalClientIntentJournal): Boolean =
            recheckPairedPhysical(journal)
        override fun capturePhysicalRecovery(ledger: PairedDeviceActorAllocationJournal): LocalPhysicalExternalCustody? =
            if (!ownsPairedPhysicalRecovery(ledger) || !isCurrent()) null else loans.capture()
        override suspend fun recheckPhysicalRecovery(ledger: PairedDeviceActorAllocationJournal): Boolean =
            recheckPairedPhysicalRecovery(ledger)
        override suspend fun close() = this@AndroidLocalClientJournalOwner.close()
    }

    // This private constructor is reached only AFTER the unchanged full typed validator,
    // native head admission and exact binding/continuity checks in the factories below.
    // A real custody or a lower file/head API cannot construct this successful owner.
    // The loan census is declared BEFORE init: attaching this owner passes its facet.
    private val loans = ClientJournalPhysicalLoans()

    /** Shared work fences this owner's physical loans through this internal facet. */
    internal val physicalFacet: ClientJournalPhysicalOwner get() = loans
    init {
        file.attachSuccessfulOwner(this)
        actorAllocationJournal?.attachSuccessfulOwner(paired)
    }

    /** Final memory-only denial; safe for the registered transaction participant read. */
    internal val physicalDenied: Boolean get() = loans.physicalDenied
    internal val physicalLoansDrained: Boolean get() = loans.physicalLoansDrained

    private fun ownsPairedPhysical(journal: LocalClientIntentJournal): Boolean =
        file.pairedActorPhysicalCustody != null && file.kind == ClientJournalKind.INTENTS &&
            intentJournal === journal && credentialJournal == null && actorAllocationJournal == null &&
            journal.owner == file.pairedActorPhysicalCustody.identity

    private suspend fun recheckPairedPhysical(journal: LocalClientIntentJournal): Boolean {
        if (physicalDenied || !ownsPairedPhysical(journal) || !isCurrent()) return false
        val checked = file.owned {
            object : ClientJournalTask<Boolean> {
                override fun execute(): Boolean {
                    check(!physicalDenied && ownsPairedPhysical(journal) && isCurrent())
                    AndroidEncryptedClientIntentJournal.validateExisting(file)
                    file.assertContinuity()
                    return !physicalDenied && ownsPairedPhysical(journal) && isCurrent()
                }
                override fun discard(value: Boolean) = Unit
                override fun clearInputs() = Unit
            }
        }
        return checked is ClientJournalOutcome.Value && checked.value && !physicalDenied &&
            ownsPairedPhysical(journal) && isCurrent()
    }

    private fun ownsPairedPhysicalRecovery(ledger: PairedDeviceActorAllocationJournal): Boolean =
        file.kind == ClientJournalKind.ACTOR_ALLOCATIONS && file.pairedDeviceAllocationCustody != null &&
            actorAllocationJournal === ledger && intentJournal == null && credentialJournal == null

    private suspend fun recheckPairedPhysicalRecovery(ledger: PairedDeviceActorAllocationJournal): Boolean {
        if (!ownsPairedPhysicalRecovery(ledger) || !isCurrent()) return false
        val result = file.owned {
            object : ClientJournalTask<Boolean> {
                override fun execute(): Boolean {
                    check(ownsPairedPhysicalRecovery(ledger) && isCurrent())
                    PairedDeviceActorAllocationJournal.validateExisting(file, checkNotNull(file.pairedDeviceAllocationCustody))
                    file.assertContinuity()
                    return ownsPairedPhysicalRecovery(ledger) && isCurrent()
                }
                override fun discard(value: Boolean) = Unit
                override fun clearInputs() = Unit
            }
        }
        return result is ClientJournalOutcome.Value && result.value && ownsPairedPhysicalRecovery(ledger) && isCurrent()
    }

    /** Immutable reference/scalar join to THIS successful owner's private employee binding. */
    internal fun ownsEmployeePhysical(custody: AndroidEmployeeClientCustody): Boolean =
        file.employeePhysicalCustody === custody && credentialJournal == null &&
            intentJournal?.owner == LocalClientIdentity(custody.scope, custody.actorId, custody.deviceId) &&
            file.journalId == custody.physicalEnrollmentHistory.journalId && file.keyId == custody.physicalEnrollmentHistory.journalKeyId

    /** No native IO or grant callback. Actual currentness and FULL typed validation follow
     * outside Room under this same retained native worker before any backend IO is attempted. */
    internal fun captureEmployeePhysical(custody: AndroidEmployeeClientCustody): LocalPhysicalExternalCustody? =
        if (!ownsEmployeePhysical(custody)) null else loans.capture()

    internal suspend fun recheckEmployeePhysical(custody: AndroidEmployeeClientCustody): Boolean {
        if (physicalDenied || !ownsEmployeePhysical(custody)) return false
        val checked = file.owned {
            object : ClientJournalTask<Unit> {
                override fun execute() {
                    check(!physicalDenied)
                    file.requireEmployeePhysicalCustody(custody)
                    // Do not substitute structural decoding, a native digest/head result,
                    // claimed-open allocation, or a callback for this complete typed codec.
                    AndroidEncryptedClientIntentJournal.validateExisting(file)
                    file.requireEmployeePhysicalCustody(custody)
                    check(!physicalDenied && ownsEmployeePhysical(custody) && custody.isCurrent())
                }
                override fun discard(value: Unit) = Unit
                override fun clearInputs() = Unit
            }
        }
        // Busy native work is a refusal, not owner retirement. Real native/validation failure
        // already synchronously denies this owner through the retained work object below.
        return checked is ClientJournalOutcome.Value && !physicalDenied && ownsEmployeePhysical(custody)
    }

    /** The shared original gate's view of THIS exact successful owner (stable identity). */
    internal val physicalEmployee: CohostEmployeePhysicalOwner = object : CohostEmployeePhysicalOwner {
        override val physicalDenied: Boolean get() = this@AndroidLocalClientJournalOwner.physicalDenied
        override fun ownsEmployeePhysical(custody: AndroidEmployeeClientCustody): Boolean =
            this@AndroidLocalClientJournalOwner.ownsEmployeePhysical(custody)
        override suspend fun recheckEmployeePhysical(custody: AndroidEmployeeClientCustody): Boolean =
            this@AndroidLocalClientJournalOwner.recheckEmployeePhysical(custody)
        override fun captureEmployeePhysical(custody: AndroidEmployeeClientCustody): LocalPhysicalExternalCustody? =
            this@AndroidLocalClientJournalOwner.captureEmployeePhysical(custody)
    }

    internal fun denyPhysical() = loans.denyPhysical()

    internal suspend fun awaitPhysicalDrain() = loans.awaitPhysicalDrain()

    /** Success means actual native close AFTER all physical loans drain, not cancellation. */
    public suspend fun close() { file.closeOwner() }

    /** Exact successful worker ownership and synchronous terminal denial. Every actual
     * read/write still performs full protected file/key/head continuity inside that worker. */
    public fun isCurrent(): Boolean = !physicalDenied && file.isCurrentOwner(this)

    /** Read-only proof for the explicit between-journals continuation, never an empty fallback. */
    internal suspend fun verifyUnusedOriginalCredentials(): Boolean = file.owned {
        object : ClientJournalTask<Unit> {
            override fun execute() { file.requireUnusedOriginalCredentials() }
            override fun discard(value: Unit) = Unit
            override fun clearInputs() = Unit
        }
    } is ClientJournalOutcome.Value

    override fun toString(): String = "AndroidLocalClientJournalOwnerV1([REDACTED])"

    internal companion object {
        /**
         * Coordinates come only from the actual original installation. Existing-only opens
         * never create keys/files; explicit enrollment requires its fully admitted pristine C1.
         * Unknown close retains the process lease. No journal is delivered before native head,
         * full manifest and complete archive validation.
         */
        suspend fun acquireOriginal(
            application: Application,
            binding: AndroidOriginalLocalClient,
            kind: ClientJournalKind,
            enroll: Boolean,
            recoverWrites: Boolean = false,
        ): ClientJournalOutcome<AndroidLocalClientJournalOwner> {
            check(!enroll || !recoverWrites)
            if (kind !in setOf(ClientJournalKind.CREDENTIALS, ClientJournalKind.INTENTS)) return ClientJournalOutcome.Unavailable
            if (!binding.belongsTo(application) || (enroll && !binding.permitsFirstEnrollment()))
                return ClientJournalOutcome.Unavailable
            val c = binding.material.coordinates
            val deviceOwner = LocalClientDeviceIdentity(c.scope, c.deviceId)
            val actorId = if (kind == ClientJournalKind.INTENTS) c.firstActorId else null
            val journalId = originalClientJournalId(binding, kind, "journal")
            val keyId = originalClientJournalId(binding, kind, "key")
            val protection = binding.material.protection
            val ids = listOf(deviceOwner.scope.organizationId, deviceOwner.scope.companyId,
                deviceOwner.scope.branchId, deviceOwner.deviceId, journalId, keyId) + listOfNotNull(actorId)
            if (ids.any { !ANDROID_CLIENT_UUID_V1.matches(it.value) } || journalId == keyId)
                return ClientJournalOutcome.Unavailable
            val lease = ClientJournalProcessLease.acquire(journalId)
                ?: return ClientJournalOutcome.Unavailable
            val work = try { ClientJournalWork(lease, AndroidClientJournalProcess()) }
            catch (cancelled: CancellationException) { lease.releaseUnused(); throw cancelled }
            catch (_: Exception) {
                lease.releaseUnused(); return ClientJournalOutcome.Unavailable
            }
            val file = try { AndroidClientJournalFile(application, deviceOwner, actorId, journalId,
                keyId, protection, work, AndroidClientJournalBinding.Original(binding)) }
            catch (cancelled: CancellationException) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                throw cancelled
            } catch (_: Exception) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                return ClientJournalOutcome.Unavailable
            }
            // Retain partial acquisition BEFORE the first native open. An unknown close keeps it.
            lease.retain(file, work)
            var delivered = false
            try {
                val result = work.run {
                    object : ClientJournalTask<AndroidLocalClientJournalOwner> {
                        override fun execute(): AndroidLocalClientJournalOwner {
                            file.openNative(enroll, recoverWrites)
                            when (file.kind) {
                                ClientJournalKind.CREDENTIALS ->
                                    AndroidEncryptedClientCredentialJournal.validateExisting(file)
                                ClientJournalKind.INTENTS ->
                                    AndroidEncryptedClientIntentJournal.validateExisting(file)
                                ClientJournalKind.ACTOR_ALLOCATIONS, ClientJournalKind.READ_VIEWS_V1 -> error("client.original.kind")
                            }
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                            check(binding.isCurrent() && (!enroll || binding.permitsFirstEnrollment()))
                            return AndroidLocalClientJournalOwner(file)
                        }
                        override fun discard(value: AndroidLocalClientJournalOwner) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
                delivered = result is ClientJournalOutcome.Value
                return result
            } finally {
                if (!delivered) withContext(NonCancellable) { work.requestClose { file.closeNative() }.await() }
            }
        }

        /** A real consumed employee and exact STARTED/open allocation, never another original
         * firstActor, arbitrary actor constructor or second device credential owner. */
        suspend fun acquireEmployee(
            application: Application,
            custody: AndroidEmployeeClientCustody,
            allocation: NativeEmployeeJournalAllocation,
            trainingSlot: LocalTrainingCompositionSlot? = null,
        ): ClientJournalOutcome<AndroidLocalClientJournalOwner> {
            currentCoroutineContext().ensureActive()
            if (!custody.belongsTo(application) || !allocation.belongsTo(custody.native)) return ClientJournalOutcome.Unavailable
            val c = custody.material.coordinates
            val deviceOwner = LocalClientDeviceIdentity(custody.scope, custody.deviceId)
            val actorId = custody.actorId; val journalId = allocation.journalId; val keyId = allocation.keyId
            val ids = listOf(deviceOwner.scope.organizationId, deviceOwner.scope.companyId, deviceOwner.scope.branchId,
                deviceOwner.deviceId, actorId, journalId, keyId)
            if (ids.any { !ANDROID_CLIENT_UUID_V1.matches(it.value) } || journalId == keyId || actorId == c.firstActorId ||
                c.scope != deviceOwner.scope || c.deviceId != deviceOwner.deviceId) return ClientJournalOutcome.Unavailable
            // The actual native owner claims this ONE open before any client key/file/native
            // operation. Reusing a lost ENROLL attempt never creates a missing namespace.
            allocation.claimOriginalJournalOpen()
            if (!allocation.belongsTo(custody.native) || !allocation.originalOpenClaimed()) return ClientJournalOutcome.Unavailable
            val enroll = allocation.action == NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE
            val recoverWrites = allocation.action == NativeEmployeeClientJournalAction.RECOVER_PENDING_WRITES
            val lease = ClientJournalProcessLease.acquire(journalId) ?: return ClientJournalOutcome.Unavailable
            val work = try { ClientJournalWork(lease, AndroidClientJournalProcess()) }
            catch (cancelled: CancellationException) { lease.releaseUnused(); throw cancelled }
            catch (_: Exception) {
                lease.releaseUnused(); return ClientJournalOutcome.Unavailable
            }
            val file = try { AndroidClientJournalFile(application, deviceOwner, actorId, journalId,
                keyId, custody.material.protection, work, AndroidClientJournalBinding.Employee(custody, allocation, trainingSlot)) }
            catch (cancelled: CancellationException) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                throw cancelled
            } catch (_: Exception) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                return ClientJournalOutcome.Unavailable
            }
            lease.retain(file, work)
            var delivered = false
            try {
                val result = work.run {
                    object : ClientJournalTask<AndroidLocalClientJournalOwner> {
                        override fun execute(): AndroidLocalClientJournalOwner {
                            file.openNative(enroll, recoverWrites)
                            check(file.kind == ClientJournalKind.INTENTS)
                            AndroidEncryptedClientIntentJournal.validateExisting(file)
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                            check(custody.isCurrent() && allocation.belongsTo(custody.native) && allocation.originalOpenClaimed())
                            return AndroidLocalClientJournalOwner(file)
                        }
                        override fun discard(value: AndroidLocalClientJournalOwner) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
                delivered = result is ClientJournalOutcome.Value
                return result
            } finally {
                if (!delivered) withContext(NonCancellable) { work.requestClose { file.closeNative() }.await() }
            }
        }

        /** Credential-only acquisition from the actual approved additional-device source.
         * The one original claim precedes client key/file IO; existing-only actions never
         * enroll missing aliases/files/heads. Final target handoff belongs to the aggregate. */
        suspend fun acquirePairedDevice(application: Application, custody: PairedDeviceCredentialJournalCustody):
            ClientJournalOutcome<AndroidLocalClientJournalOwner> {
            currentCoroutineContext().ensureActive()
            if (!custody.belongsTo(application) || !custody.isCurrent()) return ClientJournalOutcome.Unavailable
            if (!custody.claimOriginalJournalOpen(application) || !custody.originalOpenClaimed())
                return ClientJournalOutcome.Unavailable
            val deviceOwner = LocalClientDeviceIdentity(custody.scope, custody.deviceId)
            val journalId = custody.journalId; val keyId = custody.keyId
            val ids = listOf(deviceOwner.scope.organizationId, deviceOwner.scope.companyId,
                deviceOwner.scope.branchId, deviceOwner.deviceId, journalId, keyId)
            if (ids.any { !ANDROID_CLIENT_UUID_V1.matches(it.value) } || journalId == keyId)
                return ClientJournalOutcome.Unavailable
            val enroll = custody.action == LocalPairedDeviceCredentialJournalAction.ENROLL
            val recoverWrites = custody.action == LocalPairedDeviceCredentialJournalAction.RECOVER
            val lease = ClientJournalProcessLease.acquire(journalId) ?: return ClientJournalOutcome.Unavailable
            val work = try { ClientJournalWork(lease, AndroidClientJournalProcess()) }
            catch (cancelled: CancellationException) { lease.releaseUnused(); throw cancelled }
            catch (_: Exception) {
                lease.releaseUnused(); return ClientJournalOutcome.Unavailable
            }
            val file = try { AndroidClientJournalFile(application, deviceOwner, null, journalId, keyId,
                custody.protection, work, AndroidClientJournalBinding.PairedDevice(custody)) }
            catch (cancelled: CancellationException) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                throw cancelled
            } catch (_: Exception) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                return ClientJournalOutcome.Unavailable
            }
            lease.retain(file, work) // Retain the partial real owner before any native IO.
            var delivered = false
            try {
                val result = work.run {
                    object : ClientJournalTask<AndroidLocalClientJournalOwner> {
                        override fun execute(): AndroidLocalClientJournalOwner {
                            file.openNative(enroll, recoverWrites)
                            check(file.kind == ClientJournalKind.CREDENTIALS && file.actorId == null)
                            AndroidEncryptedClientCredentialJournal.validateExisting(file)
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                            check(custody.isCurrent() && custody.originalOpenClaimed())
                            return AndroidLocalClientJournalOwner(file)
                        }
                        override fun discard(value: AndroidLocalClientJournalOwner) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
                delivered = result is ClientJournalOutcome.Value
                return result
            } finally {
                if (!delivered) withContext(NonCancellable) { work.requestClose { file.closeNative() }.await() }
            }
        }

        /** The second once-only native pre-transfer claim owns allocation metadata only.
         * ENROLL requires the same actual original fresh device enrollment; other dispositions
         * cannot create a missing ledger, alias, directory, lock, manifest or native head. */
        suspend fun acquirePairedActorAllocations(application: Application,
            custody: PairedDeviceCredentialJournalCustody): ClientJournalOutcome<AndroidLocalClientJournalOwner> {
            currentCoroutineContext().ensureActive()
            if (!custody.belongsTo(application) || !custody.isCurrent() ||
                !custody.claimOriginalActorAllocationJournalOpen(application) ||
                !custody.originalActorAllocationOpenClaimed()) return ClientJournalOutcome.Unavailable
            return acquirePairedBound(application, LocalClientDeviceIdentity(custody.scope, custody.deviceId), null,
                pairedActorAllocationJournalId(custody, "journal"), pairedActorAllocationJournalId(custody, "key"),
                custody.protection, AndroidClientJournalBinding.PairedActorAllocations(custody), custody.action)
        }

        /** Only a fully forced original allocation AND private actual fresh Current capture
         * can consume this exact actor open. No first-cohost/employee borrowing is possible. */
        suspend fun acquirePairedActor(application: Application,
            custody: PairedDeviceActorJournalCustody): ClientJournalOutcome<AndroidLocalClientJournalOwner> {
            currentCoroutineContext().ensureActive()
            if (!custody.belongsTo(application) || !custody.isCurrent() ||
                !custody.claimOriginalJournalOpen(application) || !custody.originalOpenClaimed())
                return ClientJournalOutcome.Unavailable
            val identity = custody.identity
            return acquirePairedBound(application, LocalClientDeviceIdentity(identity.scope, identity.deviceId),
                identity.actorId, custody.journalId, custody.keyId, custody.protection,
                AndroidClientJournalBinding.PairedActor(custody), custody.action)
        }

        private suspend fun acquirePairedBound(application: Application, deviceOwner: LocalClientDeviceIdentity,
            actorId: DomainId?, journalId: DomainId, keyId: DomainId, protection: SelfOwnedKeyProtectionV1,
            binding: AndroidClientJournalBinding, action: LocalPairedDeviceCredentialJournalAction):
            ClientJournalOutcome<AndroidLocalClientJournalOwner> {
            val ids = listOf(deviceOwner.scope.organizationId, deviceOwner.scope.companyId,
                deviceOwner.scope.branchId, deviceOwner.deviceId, journalId, keyId) + listOfNotNull(actorId)
            if (ids.any { !ANDROID_CLIENT_UUID_V1.matches(it.value) } || journalId == keyId || !binding.isCurrent())
                return ClientJournalOutcome.Unavailable
            val lease = ClientJournalProcessLease.acquire(journalId) ?: return ClientJournalOutcome.Unavailable
            val work = try { ClientJournalWork(lease, AndroidClientJournalProcess()) }
            catch (cancelled: CancellationException) { lease.releaseUnused(); throw cancelled }
            catch (_: Exception) {
                lease.releaseUnused(); return ClientJournalOutcome.Unavailable
            }
            val file = try { AndroidClientJournalFile(application, deviceOwner, actorId, journalId, keyId,
                protection, work, binding) }
            catch (cancelled: CancellationException) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                throw cancelled
            } catch (_: Exception) {
                withContext(NonCancellable) { work.requestClose { /* no native open was attempted */ }.await() }
                return ClientJournalOutcome.Unavailable
            }
            lease.retain(file, work)
            val enroll = action == LocalPairedDeviceCredentialJournalAction.ENROLL
            val recoverWrites = action == LocalPairedDeviceCredentialJournalAction.RECOVER
            var delivered = false
            try {
                val result = work.run {
                    object : ClientJournalTask<AndroidLocalClientJournalOwner> {
                        override fun execute(): AndroidLocalClientJournalOwner {
                            file.openNative(enroll, recoverWrites)
                            when (file.kind) {
                                ClientJournalKind.ACTOR_ALLOCATIONS -> PairedDeviceActorAllocationJournal.validateExisting(file,
                                    checkNotNull(file.pairedDeviceAllocationCustody))
                                ClientJournalKind.INTENTS -> AndroidEncryptedClientIntentJournal.validateExisting(file)
                                ClientJournalKind.CREDENTIALS, ClientJournalKind.READ_VIEWS_V1 -> error("client.paired.actor.kind")
                            }
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                            check(binding.isCurrent())
                            return AndroidLocalClientJournalOwner(file)
                        }
                        override fun discard(value: AndroidLocalClientJournalOwner) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
                delivered = result is ClientJournalOutcome.Value
                return result
            } finally {
                if (!delivered) withContext(NonCancellable) { work.requestClose { file.closeNative() }.await() }
            }
        }
    }
}

/**
 * Android configuration of the shared [ClientJournalFileCore]: same-lifetime native continuity with
 * AndroidKeyStore keys/heads and POSIX custody. Callers supply no SecretKey, path, clock or verifier.
 */
internal class AndroidClientJournalFile private constructor(
    deviceOwner: LocalClientDeviceIdentity,
    actorId: DomainId?,
    journalId: DomainId,
    keyId: DomainId,
    protection: SelfOwnedKeyProtectionV1,
    work: ClientJournalWork,
    private val journalBinding: AndroidClientJournalBinding,
    native: AndroidClientJournalNative,
) : ClientJournalFileCore(deviceOwner, actorId, journalId, keyId, protection, work, journalBinding, native) {
    constructor(application: Application, deviceOwner: LocalClientDeviceIdentity, actorId: DomainId?, journalId: DomainId,
        keyId: DomainId, protection: SelfOwnedKeyProtectionV1, work: ClientJournalWork, journalBinding: AndroidClientJournalBinding) :
        this(deviceOwner, actorId, journalId, keyId, protection, work, journalBinding,
            AndroidClientJournalNative(
                application = application,
                work = work,
                protection = protection,
                isReadViews = false,
                dataKeyAlias = journalBinding.keyAliasNamespace + journalId.value + "/" + keyId.value,
            ))

    val employeePhysicalCustody: AndroidEmployeeClientCustody? = (journalBinding as? AndroidClientJournalBinding.Employee)?.custody
    val pairedDeviceAllocationCustody: PairedDeviceCredentialJournalCustody? =
        (journalBinding as? AndroidClientJournalBinding.PairedActorAllocations)?.custody
    val pairedActorPhysicalCustody: PairedDeviceActorJournalCustody? =
        (journalBinding as? AndroidClientJournalBinding.PairedActor)?.custody

    override fun initialManifest(): ByteArray = when (kind) {
        ClientJournalKind.CREDENTIALS -> if (journalBinding is AndroidClientJournalBinding.PairedDevice)
            AndroidEncryptedClientCredentialJournal.pairedDeviceEmptyManifest(this)
        else AndroidEncryptedClientCredentialJournal.originalEmptyManifest(this)
        ClientJournalKind.INTENTS -> AndroidEncryptedClientIntentJournal.originalEmptyManifest(this)
        ClientJournalKind.ACTOR_ALLOCATIONS ->
            PairedDeviceActorAllocationJournal.originalEmptyManifest(this, checkNotNull(pairedDeviceAllocationCustody))
        ClientJournalKind.READ_VIEWS_V1 -> error("client.read-views.separate-purpose")
    }

    fun requireEmployeePhysicalCustody(custody: AndroidEmployeeClientCustody) {
        work.requireActive()
        known(kind == ClientJournalKind.INTENTS && employeePhysicalCustody === custody && journalBinding.isCurrent())
    }

    fun attachSuccessfulOwner(owner: AndroidLocalClientJournalOwner) {
        attachAdmittedOwner(owner.physicalFacet)
    }

    fun isCurrentOwner(owner: AndroidLocalClientJournalOwner): Boolean = work.isCurrentOwner(owner.physicalFacet)

    /** Positive proof that the FIRST journal completed enrollment and has never held work. */
    fun requireUnusedOriginalCredentials() {
        val original = (journalBinding as? AndroidClientJournalBinding.Original)?.original ?: error("client.journal.original-required")
        known(kind == ClientJournalKind.CREDENTIALS && original.permitsFirstEnrollment())
        assertContinuity()
        requireInitialHead()
        readManifest(MAX_CLIENT_CREDENTIAL_BYTES).useWiped { actual ->
            AndroidEncryptedClientCredentialJournal.originalEmptyManifest(this).useWiped { initial ->
                known(actual.contentEquals(initial))
            }
        }
        assertContinuity()
        known(original.permitsFirstEnrollment())
    }
}

/**
 * Android POSIX/KeyStore custody seam of the shared [ClientJournalFileCore]: owned no-backup
 * directories, descriptors, exclusive lock, no-replace publication and AndroidKeyStore keys/heads.
 */
internal class AndroidClientJournalNative(
    private val application: Application,
    private val work: ClientJournalWork,
    private val protection: SelfOwnedKeyProtectionV1,
    private val isReadViews: Boolean = false,
    private val dataKeyAlias: String? = null,
) : ClientJournalNative {
    override fun forkReadViews(work: ClientJournalWork): ClientJournalNative =
        AndroidClientJournalNative(application, work, protection, isReadViews = true, dataKeyAlias = null)

    override fun readViewPurposeExists(rootName: String, journalId: DomainId): Boolean {
        work.requireActive()
        val current = AndroidClientJournalEnvironment.capture(application, work)
        return !absent(File(File(current.noBackupDirectory, rootName), journalId.value))
    }

    private var readViewResetLock: FileLock? = null

    override fun quarantineReadViews(purpose: ClientReadViewPurpose) {
        work.requireActive()
        assertBase() // Existing parent descriptors, actual original lock and application.
        check(readViewResetLock == null)
        val cacheRoot = File(environment.noBackupDirectory, purpose.rootName)
        known(cacheRoot != root && cacheRoot.parentFile == environment.noBackupDirectory)
        val cache = File(cacheRoot, purpose.journalId.value)
        var cacheRootDescriptor: OwnedDescriptor? = null
        var cacheLockDescriptor: OwnedDescriptor? = null
        try {
            if (!absent(cacheRoot)) {
                val base = stamp(Os.lstat(cacheRoot.path))
                requireDirectory(base, owned = true)
                known(base.device == heldDirectories.getValue(root).second.device)
                holdDirectory(cacheRoot, base)
                cacheRootDescriptor = heldDirectories.getValue(cacheRoot).first
                if (!absent(cache)) {
                    val previous = stamp(Os.lstat(cache.path))
                    requireDirectory(previous, owned = true)
                    known(previous.device == base.device)
                    val lockPath = File(cache, LOCK)
                    if (!absent(lockPath)) {
                        val expected = stamp(Os.lstat(lockPath.path))
                        requireFile(expected, 0, allowEmpty = true)
                        val descriptor = openDescriptor(lockPath,
                            OsConstants.O_WRONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW, 0)
                        cacheLockDescriptor = descriptor
                        val output = FileOutputStream(descriptor.fd)
                        descriptor.borrower = output
                        readViewResetLock = try { output.channel.tryLock() }
                            catch (_: OverlappingFileLockException) { null }
                        known(readViewResetLock?.isValid == true && expected.sameFile(stamp(Os.fstat(descriptor.fd))) &&
                            expected.sameFile(stamp(Os.lstat(lockPath.path))))
                    }
                    val destination = (0 until ClientReadViewPurpose.MAX_QUARANTINES)
                        .map { File(cacheRoot, purpose.journalId.value + ".quarantine-" + it) }
                        .firstOrNull { absent(it) } ?: error("client.read-views.quarantine-capacity")
                    work.requireActive()
                    known(previous.sameDirectory(stamp(Os.lstat(cache.path))) && base.sameDirectory(stamp(Os.lstat(cacheRoot.path))))
                    Os.rename(cache.path, destination.path)
                    known(absent(cache) && previous.sameDirectory(stamp(Os.lstat(destination.path))))
                    Os.fsync(checkNotNull(cacheRootDescriptor).fd)
                    known(base.sameDirectory(stamp(Os.fstat(checkNotNull(cacheRootDescriptor).fd))) &&
                        base.sameDirectory(stamp(Os.lstat(cacheRoot.path))))
                }
            }
            // Invalidate parent's alias/key caches before inspecting/deleting keys created by the
            // forked read-views child after the parent opened.
            cachedAliases = null
            inspectedKeys.remove(purpose.dataKeyAlias)
            inspectedKeys.keys.removeAll { it.startsWith(purpose.headKeyPrefix) }
            val heads = keyNames(purpose.headKeyPrefix)
            known(heads.size <= ClientReadViewPurpose.MAX_RESET_HEAD_KEYS && heads.distinct().size == heads.size &&
                heads.all { it.startsWith(purpose.headKeyPrefix) })
            for (name in heads + listOf(purpose.dataKeyAlias)) {
                environment.requireCurrent(work, forceFull = true)
                if (keyExists(name)) deleteKey(name)
                known(!keyExists(name))
            }
            known(keyNames(purpose.headKeyPrefix).isEmpty())
            for (sidecar in listOf(
                File(cacheRoot, "${purpose.journalId.value}.rvh"),
                File(cacheRoot, "${purpose.journalId.value}.rvh.tmp"),
            )) {
                if (!absent(sidecar)) {
                    Os.remove(sidecar.path)
                    cacheRootDescriptor?.let { Os.fsync(it.fd) }
                }
            }
            assertBase()
        } finally {
            try {
                readViewResetLock?.let { held -> held.release(); known(!held.isValid); readViewResetLock = null }
                cacheLockDescriptor?.let(::closeDescriptor)
                cacheRootDescriptor?.let { descriptor ->
                    closeDescriptor(descriptor)
                    heldDirectories.remove(cacheRoot)
                }
            } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }
    private lateinit var environment: AndroidClientJournalEnvironment
    private lateinit var root: File
    private lateinit var directory: File
    private lateinit var archiveDirectory: File
    private var archiveHeld = false
    private val descriptors = mutableListOf<OwnedDescriptor>()
    private val streams = mutableListOf<OwnedDirectoryCursor>()
    private val ancestors = linkedMapOf<File, Stamp>()
    private val heldDirectories = linkedMapOf<File, Pair<OwnedDescriptor, Stamp>>()
    private var lockDescriptor: OwnedDescriptor? = null
    private var lockChannel: FileChannel? = null
    private var lock: FileLock? = null
    private var lockStamp: Stamp? = null
    private var keyStore: KeyStore? = null
    private var openedJournalId: DomainId? = null
    private var headMarkersFile: File? = null
    private val headMarkers = LinkedHashSet<String>()
    private val inspectedKeys = HashMap<String, Pair<SecretKey, AndroidNativeKeySecurity>>()
    private var cachedAliases: MutableSet<String>? = null
    private var cachedHeadSecurity: AndroidNativeKeySecurity? = null
    // Tracks the exact immutable file stamp and directory syncs just performed by publishPrepared()
    // so finishPreparedWrite()'s immediate post-publish readSnapshot(force=true) and syncDirectories()
    // do not repeat redundant eMMC fsync() barriers on the exact same already-synced file/dirs.
    private var lastPublishedFileStamp: Stamp? = null
    private var lastPublishedDirSynced: Boolean = false
    private var lastPublishedArchiveDirSynced: Boolean = false

    private fun headMarkerFileName(journalId: DomainId): String =
        if (isReadViews) "${journalId.value}.rvh" else "${journalId.value}.heads"

    private fun isHeadPrefix(prefix: String): Boolean =
        prefix.startsWith(READ_VIEW_HEAD_PREFIX) || prefix.contains("-head.")

    private fun isHeadAlias(name: String): Boolean {
        if (!isHeadPrefix(name)) return false
        val lastSlash = name.lastIndexOf('/')
        if (lastSlash <= 0 || name.length - lastSlash - 1 != 64) return false
        val prevSlash = name.lastIndexOf('/', lastSlash - 1)
        if (prevSlash <= 0 || lastSlash - prevSlash - 1 != 16) return false
        return true
    }

    private fun headMarkersAad(): ByteArray {
        val journalId = requireNotNull(openedJournalId)
        val out = ByteBuffer.allocate(2048)
        try {
            fun text(value: String) {
                value.encodeToByteArray(throwOnInvalidSequence = true).useWiped {
                    out.putInt(it.size)
                    out.put(it)
                }
            }
            text("ukkera.android.head-markers/v1")
            text(environment.targetDigest)
            text(environment.volumeUuid)
            text(directory.path)
            out.putInt(environment.uid)
            out.putLong(heldDirectories.getValue(root).second.inode)
            out.putLong(heldDirectories.getValue(directory).second.inode)
            text(journalId.value)
            text(requireNotNull(dataKeyAlias))
            return out.array().copyOf(out.position())
        } finally {
            out.array().fill(0)
        }
    }

    private fun persistHeadMarkers() {
        val target = requireNotNull(headMarkersFile)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        val plaintext = headMarkers.sorted().joinToString("\n").encodeToByteArray()
        val payload = try {
            if (isReadViews) {
                plaintext.copyOf()
            } else {
                val (nonce, ciphertext) = headMarkersAad().useWiped { aad ->
                    encrypt(requireNotNull(dataKeyAlias), aad, plaintext)
                }
                try {
                    known(nonce.size == 12 && ciphertext.size == plaintext.size + 16)
                    ByteBuffer.allocate(4 + nonce.size + ciphertext.size)
                        .putInt(HEAD_MARKERS_MAGIC)
                        .put(nonce)
                        .put(ciphertext)
                        .array()
                } finally {
                    nonce.fill(0)
                    ciphertext.fill(0)
                }
            }
        } finally {
            plaintext.fill(0)
        }
        try {
            if (!absent(tmp)) Os.remove(tmp.path)
            val descriptor = openDescriptor(
                tmp,
                OsConstants.O_RDWR or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW or OsConstants.O_CREAT or OsConstants.O_EXCL,
                FILE_MODE,
            )
            try {
                var offset = 0
                while (offset < payload.size) {
                    work.requireActive()
                    val written = Os.write(descriptor.fd, payload, offset, payload.size - offset)
                    known(written > 0 && written <= payload.size - offset)
                    offset += written
                }
                if (!isReadViews) Os.fsync(descriptor.fd)
                closeDescriptor(descriptor)
            } finally {
                if (!descriptor.closeStarted) closeDescriptor(descriptor)
            }
            Os.rename(tmp.path, target.path)
            if (!isReadViews) Os.fsync(heldDirectories.getValue(root).first.fd)
        } finally {
            payload.fill(0)
        }
    }

    private fun verifyHeadMarkersAbsentForEnroll(journalId: DomainId) {
        headMarkers.clear()
        val file = File(root, headMarkerFileName(journalId))
        headMarkersFile = file
        val needle = "/${journalId.value}/"
        // Fail closed if a leftover sidecar or legacy KeyStore head alias exists before enrollment.
        known(absent(file))
        known(absent(File(root, "${file.name}.tmp")))
        for (alias in loadAliasesSnapshot()) {
            if (isHeadPrefix(alias) && alias.contains(needle)) {
                known(false)
            }
        }
    }

    /**
     * Loads head markers strictly AFTER exclusive `acquireLock(false)` succeeds, verifying
     * `fstat == lstat` before and after reading and hardware-AEAD-authenticating non-read-view
     * `.heads` files using the journal's own `AndroidKeyStore` AES-256-GCM data key.
     */
    private fun loadHeadMarkersAfterLock() {
        val journalId = requireNotNull(openedJournalId)
        headMarkers.clear()
        val file = File(root, headMarkerFileName(journalId))
        headMarkersFile = file
        if (!absent(file)) {
            val expected = stamp(Os.lstat(file.path))
            requireFile(expected, 65_536, allowEmpty = isReadViews)
            if (expected.size > 0L) {
                val descriptor = openDescriptor(file, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW, 0)
                val raw = try {
                    known(expected.sameFile(stamp(Os.fstat(descriptor.fd))))
                    val bytes = readExact(descriptor.fd, expected.size.toInt())
                    known(expected.sameFile(stamp(Os.fstat(descriptor.fd))) && expected.sameFile(stamp(Os.lstat(file.path))))
                    bytes
                } finally {
                    if (!descriptor.closeStarted) closeDescriptor(descriptor)
                }
                try {
                    val plain = if (isReadViews) {
                        raw.copyOf()
                    } else {
                        known(raw.size >= 4 + 12 + 16)
                        val buf = ByteBuffer.wrap(raw)
                        known(buf.int == HEAD_MARKERS_MAGIC)
                        val nonce = ByteArray(12)
                        try {
                            buf.get(nonce)
                            val ciphertext = raw.copyOfRange(16, raw.size)
                            try {
                                headMarkersAad().useWiped { aad ->
                                    decrypt(requireNotNull(dataKeyAlias), nonce, ciphertext, aad)
                                }
                            } finally {
                                ciphertext.fill(0)
                            }
                        } finally {
                            nonce.fill(0)
                        }
                    }
                    try {
                        val text = plain.decodeToString(throwOnInvalidSequence = true)
                        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { headMarkers.add(it) }
                    } finally {
                        plain.fill(0)
                    }
                } finally {
                    raw.fill(0)
                }
            }
            return
        }
        // Seamless one-time upgrade from Wave 7 AndroidKeyStore head keys (only under exclusive lock).
        val ks = requireNotNull(keyStore)
        val needle = "/${journalId.value}/"
        val migrated = ArrayList<String>()
        for (alias in loadAliasesSnapshot()) {
            if (isHeadAlias(alias) && alias.contains(needle)) {
                headMarkers.add(alias)
                migrated.add(alias)
            }
        }
        if (migrated.isNotEmpty()) {
            persistHeadMarkers()
            for (alias in migrated) {
                runCatching { ks.deleteEntry(alias) }
                inspectedKeys.remove(alias)
            }
            cachedAliases = null
        }
    }

    override fun openCustody(rootName: String, journalId: DomainId, archive: Boolean, enroll: Boolean,
        enrollChecks: () -> Unit, createDataKey: () -> Unit) {
        environment = AndroidClientJournalEnvironment.capture(application, work)
        openedJournalId = journalId
        root = File(environment.noBackupDirectory, rootName)
        directory = File(root, journalId.value)
        archiveDirectory = File(directory, ARCHIVE)
        for (path in generateSequence(environment.noBackupDirectory) { it.parentFile }.toList().asReversed()) {
            val found = stamp(Os.lstat(path.path))
            requireDirectory(found, owned = false)
            if (path == environment.dataDirectory || path == environment.noBackupDirectory) known(found.uid == environment.uid)
            ancestors[path] = found
        }
        // The original native installation already owns the no-backup parent. Never use the
        // framework's creating getter, repair an existing path or infer enrollment from absence.
        holdDirectory(environment.dataDirectory, requireNotNull(ancestors[environment.dataDirectory]))
        holdDirectory(environment.noBackupDirectory, requireNotNull(ancestors[environment.noBackupDirectory]))
        keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null, null) }
        cachedAliases = null
        if (enroll) {
            if (!absent(root)) requireDirectory(stamp(Os.lstat(root.path)), owned = true)
            verifyHeadMarkersAbsentForEnroll(journalId)
            enrollChecks()
            known(absent(directory))
            createDataKey()
            if (absent(root)) createDirectory(root, environment.noBackupDirectory)
        }
        if (root !in heldDirectories) {
            holdDirectory(root, stamp(Os.lstat(root.path)).also { requireDirectory(it, owned = true) })
        }
        if (enroll) {
            headMarkersFile = File(root, headMarkerFileName(journalId))
        }
        if (enroll) createDirectory(directory, root)
        holdDirectory(directory, stamp(Os.lstat(directory.path)).also { requireDirectory(it, owned = true) })
        if (archive) {
            if (enroll) createDirectory(archiveDirectory, directory)
            holdDirectory(archiveDirectory, stamp(Os.lstat(archiveDirectory.path)).also { requireDirectory(it, owned = true) })
            archiveHeld = true
        }
    }

    override fun acquireLock(enroll: Boolean) {
        val descriptor = openDescriptor(File(directory, LOCK),
            OsConstants.O_RDWR or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW or
                (if (enroll) OsConstants.O_CREAT or OsConstants.O_EXCL else 0), if (enroll) FILE_MODE else 0)
        lockDescriptor = descriptor
        val before = stamp(Os.fstat(descriptor.fd))
        requireFile(before, 0, allowEmpty = true)
        known(before.size == 0L && before.sameFile(stamp(Os.lstat(File(directory, LOCK).path))))
        val borrower = FileOutputStream(descriptor.fd)
        descriptor.borrower = borrower
        lockChannel = borrower.channel
        lock = requireNotNull(lockChannel).tryLock() ?: error("client.journal.busy")
        lockStamp = stamp(Os.fstat(descriptor.fd))
        known(before.sameFile(requireNotNull(lockStamp)))
        if (enroll) {
            Os.fsync(descriptor.fd)
            Os.fsync(heldDirectories.getValue(directory).first.fd)
        } else {
            loadHeadMarkersAfterLock()
        }
    }

    override fun exists(name: String): Boolean = !absent(File(directory, name))
    override fun archiveExists(name: String): Boolean = !absent(File(archiveDirectory, name))

    override fun journalNames(): Set<String> {
        val found = mutableSetOf<String>()
        eachName(directory) { name -> known(found.add(name)) }
        return found
    }

    override fun archiveNames(visit: (String) -> Unit) = eachName(archiveDirectory, visit)
    override fun archiveDirectoryState(): Any? =
        if (archiveHeld) stamp(Os.fstat(heldDirectories.getValue(archiveDirectory).first.fd)) else null
    override fun deleteArchiveIfPresent(name: String) {
        work.requireActive()
        assertBase()
        val path = File(archiveDirectory, name)
        if (absent(path)) return
        val before = stamp(Os.lstat(path.path))
        val maximum = if (ClientArchiveSegmentCodecV2.isSegmentName(name)) {
            ClientJournalFileCore.MAX_SEGMENT_ENVELOPE_BYTES
        } else {
            MAX_CLIENT_ENTRY_BYTES + ClientJournalFileCore.ENVELOPE_BYTES
        }
        requireFile(before, maximum, allowEmpty = false)
        Os.remove(path.path)
        lastPublishedArchiveDirSynced = false
        Os.fsync(heldDirectories.getValue(archiveDirectory).first.fd)
        assertBase()
    }
    override fun archiveHasTwoLinks(name: String): Boolean = stamp(Os.lstat(File(archiveDirectory, name).path)).links == 2L
    override fun archiveLinkedWithTemporary(name: String): Boolean =
        stamp(Os.lstat(File(archiveDirectory, name).path)).sameFile(stamp(Os.lstat(File(directory, TEMPORARY).path)))

    override fun syncDirectories(archive: Boolean) {
        if (isReadViews) return
        val dirSynced = lastPublishedDirSynced
        val archiveSynced = lastPublishedArchiveDirSynced
        lastPublishedDirSynced = false
        lastPublishedArchiveDirSynced = false
        if (archive && !archiveSynced) Os.fsync(heldDirectories.getValue(archiveDirectory).first.fd)
        if (!dirSynced) Os.fsync(heldDirectories.getValue(directory).first.fd)
    }

    override fun removeWriteAhead() {
        work.requireActive()
        lastPublishedDirSynced = false
        lastPublishedFileStamp = null
        Os.remove(File(directory, ClientJournalWriteCodecV1.FILE_NAME).path)
        if (!isReadViews) Os.fsync(heldDirectories.getValue(directory).first.fd)
    }

    override fun assertBase() {
        environment.requireCurrent(work)
        for ((path, expected) in ancestors) known(expected.sameDirectory(stamp(Os.lstat(path.path))))
        for ((path, held) in heldDirectories) {
            known(held.second.sameDirectory(stamp(Os.fstat(held.first.fd))) &&
                held.second.sameDirectory(stamp(Os.lstat(path.path))))
        }
        val expected = requireNotNull(lockStamp)
        known(lock?.isValid == true && lockChannel?.isOpen == true &&
            expected.sameFile(stamp(Os.fstat(requireNotNull(lockDescriptor).fd))) &&
            expected.sameFile(stamp(Os.lstat(File(directory, LOCK).path))))
        val device = heldDirectories.getValue(directory).second.device
        known(expected.device == device && heldDirectories.getValue(root).second.device == device &&
            (!archiveHeld || heldDirectories.getValue(archiveDirectory).second.device == device))
    }

    override fun writeAadFacts(text: (String) -> Unit, int: (Int) -> Unit, long: (Long) -> Unit) {
        text(environment.targetDigest); text(environment.volumeUuid)
        text(directory.path); int(environment.uid)
        long(heldDirectories.getValue(root).second.inode)
        long(heldDirectories.getValue(directory).second.inode)
        long(requireNotNull(lockStamp).inode)
        long(if (archiveHeld) heldDirectories.getValue(archiveDirectory).second.inode else 0L)
    }

    override fun requireActive() = work.requireActive()

    override fun manifestFastStamp(): Any? {
        if (!isReadViews) return null
        if (!::environment.isInitialized || !environment.isLightweightCurrent()) return null
        val path = File(directory, ClientJournalFileCore.MANIFEST)
        return try {
            stamp(Os.lstat(path.path))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun logSlowKeystore(op: String, startedMs: Long) {
        val elapsed = SystemClock.elapsedRealtime() - startedMs
        if (elapsed >= 150L) {
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "android.journal.native",
                event = "slow_keystore_op",
                latencyMs = elapsed,
                fields = mapOf("op" to op, "readViews" to isReadViews.toString()),
            )
        }
    }

    private fun loadAliasesSnapshot(): MutableSet<String> {
        cachedAliases?.let { return it }
        val started = SystemClock.elapsedRealtime()
        val names = requireNotNull(keyStore).aliases()
        val all = HashSet<String>()
        var count = 0
        while (names.hasMoreElements()) {
            known(++count <= 65_536)
            all.add(names.nextElement())
        }
        cachedAliases = all
        logSlowKeystore("aliases", started)
        return all
    }

    override fun keyNames(prefix: String): List<String> {
        if (isHeadPrefix(prefix)) {
            if (headMarkersFile != null && (isReadViews == prefix.startsWith(READ_VIEW_HEAD_PREFIX))) {
                return headMarkers.filter { it.startsWith(prefix) }
            }
        }
        return loadAliasesSnapshot().filter { it.startsWith(prefix) }
    }
    override fun keyExists(name: String): Boolean {
        if (isHeadAlias(name) && headMarkersFile != null && (isReadViews == name.startsWith(READ_VIEW_HEAD_PREFIX))) {
            return name in headMarkers
        }
        cachedAliases?.let { return name in it }
        return requireNotNull(keyStore).containsAlias(name)
    }
    override fun replaceHeadKey(oldName: String, newName: String, protection: SelfOwnedKeyProtectionV1): Boolean {
        if (isHeadAlias(oldName) && isHeadAlias(newName) && headMarkersFile != null &&
            (isReadViews == oldName.startsWith(READ_VIEW_HEAD_PREFIX)) &&
            (isReadViews == newName.startsWith(READ_VIEW_HEAD_PREFIX))
        ) {
            known(oldName in headMarkers && newName !in headMarkers)
            headMarkers.remove(oldName)
            headMarkers.add(newName)
            try {
                persistHeadMarkers()
            } catch (failure: Throwable) {
                headMarkers.remove(newName)
                headMarkers.add(oldName)
                throw failure
            }
            return true
        }
        return false
    }
    override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) {
        if (isHeadAlias(name) && headMarkersFile != null && (isReadViews == name.startsWith(READ_VIEW_HEAD_PREFIX))) {
            known(name !in headMarkers)
            headMarkers.add(name)
            persistHeadMarkers()
            return
        }
        val started = SystemClock.elapsedRealtime()
        try {
            val ks = requireNotNull(keyStore)
            val inspected = createClientJournalKey(ks, name, protection)
            inspectedKeys[name] = inspected
            cachedHeadSecurity = inspected.second
            cachedAliases?.add(name)
        } catch (failure: Throwable) {
            cachedAliases = null
            inspectedKeys.remove(name)
            throw failure
        } finally {
            logSlowKeystore("createKey", started)
        }
    }
    override fun deleteKey(name: String) {
        if (isHeadAlias(name) && headMarkersFile != null && (isReadViews == name.startsWith(READ_VIEW_HEAD_PREFIX))) {
            if (headMarkers.remove(name)) persistHeadMarkers()
            return
        }
        val started = SystemClock.elapsedRealtime()
        try {
            requireNotNull(keyStore).deleteEntry(name)
            inspectedKeys.remove(name)
            cachedAliases?.remove(name)
        } catch (failure: Throwable) {
            cachedAliases = null
            inspectedKeys.remove(name)
            throw failure
        } finally {
            logSlowKeystore("deleteKey", started)
        }
    }
    override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any {
        if (isHeadAlias(name) && headMarkersFile != null && (isReadViews == name.startsWith(READ_VIEW_HEAD_PREFIX))) {
            known(name in headMarkers)
            if (!isReadViews) {
                return inspectKey(requireNotNull(dataKeyAlias), protection)
            }
            return cachedHeadSecurity ?: AndroidNativeKeySecurity.SOFTWARE
        }
        inspectedKeys[name]?.let { cached ->
            if (AndroidNativeKeyPolicy.permits(protection, cached.second)) return cached.second
        }
        val started = SystemClock.elapsedRealtime()
        return try {
            val inspected = inspectClientJournalKey(requireNotNull(keyStore), name, protection)
            inspectedKeys[name] = inspected
            cachedHeadSecurity = inspected.second
            inspected.second
        } finally {
            logSlowKeystore("inspectKey", started)
        }
    }
    override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val started = SystemClock.elapsedRealtime()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(name)) // AndroidKeyStore chooses the random IV.
            cipher.updateAAD(aad)
            val ciphertext = cipher.doFinal(plaintext)
            val nonce = cipher.iv ?: run { ciphertext.fill(0); error("client.journal.iv") }
            return nonce.copyOf() to ciphertext
        } finally {
            logSlowKeystore("encrypt", started)
        }
    }
    override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        val started = SystemClock.elapsedRealtime()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(name), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(ciphertext)
        } finally {
            logSlowKeystore("decrypt", started)
        }
    }
    private fun key(name: String): SecretKey =
        inspectedKeys[name]?.first ?: inspectClientJournalKey(requireNotNull(keyStore), name, protection).also {
            inspectedKeys[name] = it
            cachedHeadSecurity = it.second
        }.first

    override fun release() {
        known(readViewResetLock == null)
        for (stream in streams.toList().asReversed()) { stream.closeOnce(); streams.remove(stream) }
        lock?.let { held -> known(held.isValid); held.release(); known(!held.isValid); lock = null }
        for (descriptor in descriptors.toList().asReversed()) closeDescriptor(descriptor)
        known(lockChannel?.isOpen != true)
        keyStore = null
        inspectedKeys.clear()
        cachedAliases = null
        cachedHeadSecurity = null
        headMarkers.clear()
        headMarkersFile = null
        openedJournalId = null
        lastPublishedFileStamp = null
        lastPublishedDirSynced = false
        lastPublishedArchiveDirSynced = false
        heldDirectories.clear(); ancestors.clear()
    }

    private fun holdDirectory(path: File, expected: Stamp) {
        // The native adapter applies header-defined close-on-exec/no-follow atomically;
        // nonblocking open plus fstat validates the directory without Java ABI constants.
        val descriptor = openDescriptor(path,
            OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW, 0)
        known(expected.sameDirectory(stamp(Os.fstat(descriptor.fd))) &&
            expected.sameDirectory(stamp(Os.lstat(path.path))))
        heldDirectories[path] = descriptor to expected
    }
    override fun readSnapshot(name: String, archive: Boolean, maximum: Int, allowTwoLinks: Boolean, force: Boolean): ClientJournalSnapshot {
        val path = File(if (archive) archiveDirectory else directory, name)
        work.requireActive()
        val before = stamp(Os.lstat(path.path))
        requireFile(before, maximum, allowEmpty = false, allowTwoLinks = allowTwoLinks)
        val descriptor = openDescriptor(path,
            OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW, 0)
        var bytes: ByteArray? = null
        try {
            known(before.sameFile(stamp(Os.fstat(descriptor.fd))))
            if (force && !isReadViews) {
                val alreadySynced = lastPublishedFileStamp?.let { before.sameFile(it) } == true
                lastPublishedFileStamp = null
                if (!alreadySynced) Os.fsync(descriptor.fd)
            }
            bytes = readExact(descriptor.fd, before.size.toInt())
            known(before.sameFile(stamp(Os.fstat(descriptor.fd))) && before.sameFile(stamp(Os.lstat(path.path))))
            val mark = ClientJournalMark(before, digest(requireNotNull(bytes)).useWiped(::encodeHex))
            closeDescriptor(descriptor)
            return ClientJournalSnapshot(mark, requireNotNull(bytes)).also { bytes = null }
        } finally {
            bytes?.fill(0)
            if (!descriptor.closeStarted) closeDescriptor(descriptor)
        }
    }
    private fun readExact(fd: FileDescriptor, size: Int): ByteArray {
        val result = ByteArray(size)
        val tail = ByteArray(1)
        try {
            var offset = 0
            while (offset < size) {
                work.requireActive()
                val count = Os.read(fd, result, offset, size - offset)
                known(count > 0 && count <= size - offset)
                offset += count
            }
            known(Os.read(fd, tail, 0, 1) == 0)
            return result
        } catch (failure: Throwable) { result.fill(0); throw failure }
        finally { tail.fill(0) }
    }
    private fun eachName(path: File, action: (String) -> Unit) {
        work.requireActive()
        // Track the owner before native acquisition; allocation/tracking failure must not
        // leave an untracked native handle that a later close could falsely omit.
        val stream = OwnedDirectoryCursor()
        streams.add(stream)
        try {
            stream.open(path)
            while (true) {
                work.requireActive()
                val name = stream.nextName() ?: break
                known(name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name)
                action(name)
            }
            stream.closeOnce(); streams.remove(stream)
        } finally { if (!stream.closeStarted) { stream.closeOnce(); streams.remove(stream) } }
    }
    private fun openDescriptor(path: File, flags: Int, mode: Int): OwnedDescriptor {
        val descriptor = OwnedDescriptor()
        descriptors.add(descriptor) // Retain partial acquisition before the actual native open.
        descriptor.open(path, flags, mode)
        return descriptor
    }
    private fun closeDescriptor(value: OwnedDescriptor) { value.closeOnce(); descriptors.remove(value) }
    override fun publishPrepared(name: String, archive: Boolean, ciphertext: ByteArray, maximum: Int, beforePublish: () -> Unit) {
        val temporary = File(directory, "write.pending")
        val existing = !absent(temporary)
        val descriptor = openDescriptor(temporary, OsConstants.O_RDWR or OsConstants.O_NONBLOCK or
            OsConstants.O_NOFOLLOW or
            (if (existing) 0 else OsConstants.O_CREAT or OsConstants.O_EXCL), if (existing) 0 else FILE_MODE)
        try {
            val created = stamp(Os.fstat(descriptor.fd))
            requireFile(created, maximum, allowEmpty = true)
            known(created.size <= ciphertext.size && created.sameFile(stamp(Os.lstat(temporary.path))))
            if (!existing) known(created.size == 0L)
            readExact(descriptor.fd, created.size.toInt()).useWiped { prefix ->
                known(prefix.indices.all { prefix[it] == ciphertext[it] })
            }
            known(created.sameFile(stamp(Os.fstat(descriptor.fd))) &&
                created.sameFile(stamp(Os.lstat(temporary.path))))
            Os.lseek(descriptor.fd, created.size, OsConstants.SEEK_SET)
            var offset = created.size.toInt()
            while (offset < ciphertext.size) {
                work.requireActive()
                val count = Os.write(descriptor.fd, ciphertext, offset, ciphertext.size - offset)
                known(count > 0 && count <= ciphertext.size - offset)
                offset += count
            }
            if (!isReadViews) {
                Os.fsync(descriptor.fd)
            }
            val written = stamp(Os.fstat(descriptor.fd))
            requireFile(written, maximum, allowEmpty = false)
            known(written.sameIdentity(created) && written.size == ciphertext.size.toLong())
            Os.lseek(descriptor.fd, 0L, OsConstants.SEEK_SET)
            readExact(descriptor.fd, ciphertext.size).useWiped { known(it.contentEquals(ciphertext)) }
            known(written.sameFile(stamp(Os.fstat(descriptor.fd))) &&
                written.sameFile(stamp(Os.lstat(temporary.path))))
            beforePublish()
            val destination = File(if (archive) archiveDirectory else directory, name)
            if (archive) {
                // Android's app sandbox denies hard links. On API 30+ use renameat2(RENAME_NOREPLACE);
                // on API 24-29 (where nativeMoveNoReplace returns ENOSYS) we already hold the exclusive
                // FileLock + single-process ClientJournalProcessLease, so verify destination absence
                // before Os.rename and dual-directory fsync.
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        AndroidNativeFiles.moveNoReplace(heldDirectories.getValue(directory).first.fd, TEMPORARY,
                            heldDirectories.getValue(archiveDirectory).first.fd, name)
                    } catch (err: ErrnoException) {
                        if (err.errno != OsConstants.ENOSYS) throw err
                        known(absent(destination))
                        Os.rename(temporary.path, destination.path)
                    }
                } else {
                    known(absent(destination))
                    Os.rename(temporary.path, destination.path)
                }
                if (!isReadViews) {
                    Os.fsync(heldDirectories.getValue(archiveDirectory).first.fd)
                    Os.fsync(heldDirectories.getValue(directory).first.fd)
                    lastPublishedArchiveDirSynced = true
                    lastPublishedDirSynced = true
                }
            } else {
                Os.rename(temporary.path, destination.path)
                if (!isReadViews) {
                    Os.fsync(heldDirectories.getValue(directory).first.fd)
                    lastPublishedDirSynced = true
                    lastPublishedArchiveDirSynced = false
                }
            }
            if (!isReadViews) lastPublishedFileStamp = written
            val after = readSnapshot(name, archive, maximum, allowTwoLinks = false, force = false)
            try {
                known((after.mark.stamp as Stamp).sameIdentity(written) && (after.mark.stamp as Stamp).size == written.size &&
                    after.bytes.contentEquals(ciphertext))
            } finally { after.clear() }
            closeDescriptor(descriptor)
            assertBase()
        } finally {
            // Never erase a leftover temporary on error. Close only once; an uncertain native
            // close retains the descriptor and process lease rather than retrying a reused fd.
            if (!descriptor.closeStarted) closeDescriptor(descriptor)
        }
    }
    override fun removePublishedTemporary(name: String, archive: Boolean, ciphertext: ByteArray, maximum: Int, beforeRemove: () -> Unit) {
        val temporary = File(directory, "write.pending")
        if (absent(temporary)) return
        val before = stamp(Os.lstat(temporary.path))
        val linked = before.links == 2L
        val destination = File(if (archive) archiveDirectory else directory, name)
        if (linked) known(archive && before.sameFile(stamp(Os.lstat(destination.path))))
        val pending = readSnapshot(TEMPORARY, false, maximum, allowTwoLinks = linked, force = false)
        try {
            known(pending.mark.stamp == before && pending.bytes.contentEquals(ciphertext))
            val actual = readSnapshot(name, archive, maximum, allowTwoLinks = linked, force = false)
            try { known(actual.bytes.contentEquals(ciphertext)) } finally { actual.clear() }
            beforeRemove()
            known(before.sameFile(stamp(Os.lstat(temporary.path))))
            if (linked) known(before.sameFile(stamp(Os.lstat(destination.path))))
            work.requireActive()
            lastPublishedFileStamp = null
            lastPublishedDirSynced = false
            lastPublishedArchiveDirSynced = false
            Os.remove(temporary.path)
            if (!isReadViews) {
                Os.fsync(heldDirectories.getValue(directory).first.fd)
                if (archive) Os.fsync(heldDirectories.getValue(archiveDirectory).first.fd)
            }
        } finally { pending.clear() }
    }
    override fun writeNewFile(name: String, bytes: ByteArray, maximum: Int): ClientJournalMark {
        val path = File(directory, name)
        known(bytes.size in 1..maximum)
        lastPublishedFileStamp = null
        lastPublishedDirSynced = false
        lastPublishedArchiveDirSynced = false
        val descriptor = openDescriptor(path, OsConstants.O_RDWR or OsConstants.O_NONBLOCK or
            OsConstants.O_NOFOLLOW or OsConstants.O_CREAT or OsConstants.O_EXCL, FILE_MODE)
        try {
            val before = stamp(Os.fstat(descriptor.fd))
            requireFile(before, maximum, allowEmpty = true)
            known(before.size == 0L && before.sameFile(stamp(Os.lstat(path.path))))
            var offset = 0
            while (offset < bytes.size) {
                work.requireActive()
                val count = Os.write(descriptor.fd, bytes, offset, bytes.size - offset)
                known(count > 0 && count <= bytes.size - offset)
                offset += count
            }
            if (!isReadViews) {
                Os.fsync(descriptor.fd)
                Os.fsync(heldDirectories.getValue(directory).first.fd)
            }
            val after = stamp(Os.fstat(descriptor.fd))
            requireFile(after, maximum, allowEmpty = false)
            known(before.sameIdentity(after) && after.size == bytes.size.toLong() &&
                after.sameFile(stamp(Os.lstat(path.path))))
            Os.lseek(descriptor.fd, 0, OsConstants.SEEK_SET)
            readExact(descriptor.fd, bytes.size).useWiped { known(it.contentEquals(bytes)) }
            known(after.sameFile(stamp(Os.fstat(descriptor.fd))) && after.sameFile(stamp(Os.lstat(path.path))))
            closeDescriptor(descriptor)
            return ClientJournalMark(after, digest(bytes).useWiped(::encodeHex))
        } finally { if (!descriptor.closeStarted) closeDescriptor(descriptor) }
    }
    private fun absent(path: File): Boolean = try { Os.lstat(path.path); false }
        catch (missing: ErrnoException) { if (missing.errno == OsConstants.ENOENT) true else throw missing }
    private fun createDirectory(path: File, parent: File) {
        work.requireActive()
        known(absent(path))
        Os.mkdir(path.path, DIRECTORY_MODE)
        requireDirectory(stamp(Os.lstat(path.path)), owned = true)
        Os.fsync(heldDirectories.getValue(parent).first.fd)
    }
    private inner class OwnedDescriptor {
        private var native: FileDescriptor? = null
        val fd: FileDescriptor get() = checkNotNull(native)
        var borrower: FileOutputStream? = null
        var closeStarted = false
            private set
        private var closed = false
        fun open(path: File, flags: Int, mode: Int) {
            check(native == null && !closeStarted)
            try { native = AndroidNativeFiles.open(path.path, flags, mode) }
            catch (failure: AndroidNativeFiles.ClosureUncertainException) {
                work.nativeClosureUnknown()
                throw failure
            }
            val observed = AndroidNativeFiles.statusFlags(fd)
            known(AndroidNativeFiles.closeOnExec(fd) &&
                (observed and OsConstants.O_ACCMODE) == (flags and OsConstants.O_ACCMODE) &&
                (flags and OsConstants.O_NONBLOCK == 0 || observed and OsConstants.O_NONBLOCK != 0))
        }
        fun closeOnce() {
            if (closed) return
            if (closeStarted) { work.nativeClosureUnknown(); error("client.journal.descriptor-close-unknown") }
            closeStarted = true
            try {
                // FileOutputStream(FileDescriptor) borrows this descriptor on Android.
                borrower?.close()
                native?.let { AndroidNativeFiles.close(it) }
                closed = true
            } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }
    private inner class OwnedDirectoryCursor {
        private var native: AndroidNativeFiles.DirectoryCursor? = null
        var closeStarted = false
            private set
        private var closed = false
        fun open(path: File) {
            check(native == null && !closeStarted)
            try { native = AndroidNativeFiles.openDirectory(path.path) }
            catch (failure: AndroidNativeFiles.ClosureUncertainException) {
                work.nativeClosureUnknown()
                throw failure
            }
        }
        fun nextName(): String? = checkNotNull(native).nextName()
        fun closeOnce() {
            if (closed) return
            if (closeStarted) { work.nativeClosureUnknown(); error("client.journal.directory-close-unknown") }
            closeStarted = true
            try { native?.close(); closed = true }
            catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }
    internal data class Stamp(val device: Long, val inode: Long, val uid: Int, val gid: Int, val mode: Int,
        val links: Long, val size: Long, val modified: Long, val changed: Long,
        val modifiedNsec: Long = 0L, val changedNsec: Long = 0L) {
        fun sameIdentityExceptLinks(other: Stamp): Boolean = device == other.device && inode == other.inode &&
            uid == other.uid && gid == other.gid && mode == other.mode
        fun sameIdentity(other: Stamp): Boolean = sameIdentityExceptLinks(other) && links == other.links
        fun sameDirectory(other: Stamp): Boolean = sameIdentityExceptLinks(other) && OsConstants.S_ISDIR(other.mode)
        fun sameFile(other: Stamp): Boolean = sameIdentity(other) && size == other.size &&
            modified == other.modified && changed == other.changed &&
            modifiedNsec == other.modifiedNsec && changedNsec == other.changedNsec
    }
    private fun stamp(value: StructStat): Stamp {
        val mNsec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) value.st_mtim.tv_nsec else 0L
        val cNsec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) value.st_ctim.tv_nsec else 0L
        return Stamp(value.st_dev, value.st_ino, value.st_uid, value.st_gid,
            value.st_mode, value.st_nlink, value.st_size, value.st_mtime, value.st_ctime, mNsec, cNsec)
    }
    private fun requireDirectory(value: Stamp, owned: Boolean) {
        known(OsConstants.S_ISDIR(value.mode) && value.mode and 2 == 0)
        if (owned) known(value.uid == environment.uid && value.mode and 4095 == DIRECTORY_MODE)
    }
    private fun requireFile(value: Stamp, maximum: Int, allowEmpty: Boolean, allowTwoLinks: Boolean = false) {
        known(OsConstants.S_ISREG(value.mode) && value.uid == environment.uid &&
            value.mode and 4095 == FILE_MODE && (value.links == 1L || (allowTwoLinks && value.links == 2L)) &&
            value.size in (if (allowEmpty) 0L else 1L)..maximum.toLong())
    }

    private fun known(value: Boolean) { check(value) { "client.journal.unavailable" } }

    private companion object {
        const val LOCK = ClientJournalFileCore.LOCK
        const val ARCHIVE = ClientJournalFileCore.ARCHIVE
        const val TEMPORARY = ClientJournalFileCore.TEMPORARY
        const val DIRECTORY_MODE = 448 // 0700
        const val FILE_MODE = 384 // 0600
        const val READ_VIEW_HEAD_PREFIX = "ukkera.rvh.v1/"
        const val HEAD_MARKERS_MAGIC = 0x55484431 // "UHD1"
        fun digest(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
    }
}

/** Android process identity and elapsedRealtime for the shared journal work. */
internal class AndroidClientJournalProcess : ClientJournalProcess {
    private val pid = Process.myPid()
    private val uid = Process.myUid()
    init { check(pid > 0 && uid >= 0) }
    override fun matchesOriginal(): Boolean = Process.myPid() == pid && Process.myUid() == uid
    override fun elapsedMillis(): Long = SystemClock.elapsedRealtime()
}

/** Actual installed application/user/volume observations, never an injected clock or device ID. */
private class AndroidClientJournalEnvironment private constructor(
    private val application: Application,
    private val observation: Observation,
    private val userManager: UserManager,
    @Volatile private var lastFullVerifyElapsedMs: Long,
) {
    val uid: Int get() = observation.uid
    val dataDirectory: File get() = File(observation.dataPath)
    val noBackupDirectory: File get() = File(dataDirectory, "no_backup")
    val targetDigest: String get() = observation.targetDigest
    val volumeUuid: String get() = observation.volumeUuid

    fun isLightweightCurrent(): Boolean =
        Process.myUid() == observation.uid && userManager.isUserUnlocked

    fun requireCurrent(work: ClientJournalWork, forceFull: Boolean = false) {
        work.requireActive()
        check(Process.myUid() == observation.uid && userManager.isUserUnlocked) {
            "client.journal.application-changed"
        }
        val now = SystemClock.elapsedRealtime()
        if (forceFull || now - lastFullVerifyElapsedMs >= FULL_VERIFY_TTL_MS) {
            check(observe(application) == observation) { "client.journal.application-changed" }
            lastFullVerifyElapsedMs = SystemClock.elapsedRealtime()
        }
        work.requireActive()
    }

    private data class Observation(val uid: Int, val targetDigest: String, val volumeUuid: String,
        val boot: Int, val dataPath: String, val sourcePath: String, val version: Long, val updated: Long)

    companion object {
        private const val FULL_VERIFY_TTL_MS = 60_000L

        fun capture(application: Application, work: ClientJournalWork): AndroidClientJournalEnvironment {
            work.requireActive()
            val user = application.getSystemService(Context.USER_SERVICE) as? UserManager
                ?: error("client.journal.user")
            val obs = observe(application)
            return AndroidClientJournalEnvironment(
                application = application,
                observation = obs,
                userManager = user,
                lastFullVerifyElapsedMs = SystemClock.elapsedRealtime(),
            ).also { it.requireCurrent(work, forceFull = false) }
        }

        @Suppress("DEPRECATION")
        private fun observe(application: Application): Observation {
            check(Build.VERSION.SDK_INT >= AndroidNativeKeyPolicy.MINIMUM_ANDROID_API &&
                application.applicationContext === application &&
                !application.isDeviceProtectedStorage)
            val user = application.getSystemService(Context.USER_SERVICE) as? UserManager
                ?: error("client.journal.user")
            check(user.isUserUnlocked)
            val uid = Process.myUid()
            val name = application.packageName
            val pm = application.packageManager
            val installed = AndroidNativeApplicationMetadata.installedPackageInfo(pm, name)
            val app = requireNotNull(installed.applicationInfo)
            check(uid >= 0 && app.uid == uid && application.applicationInfo.uid == uid &&
                installed.packageName == name && pm.getPackagesForUid(uid)?.toSet() == setOf(name) &&
                app.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 &&
                application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0)
            val signer = requireNotNull(AndroidNativeApplicationMetadata.singleInstalledSignerSha256(installed))
            val androidId = requireNotNull(Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID))
            check(androidId.length in 1..16 && androidId.all { it in '0'..'9' || it in 'a'..'f' } &&
                androidId.any { it != '0' })
            val target = listOf("ukkera.android.client-device/v1", name, uid.toString(), signer, androidId)
                .joinToString("\n").encodeToByteArray().useWiped {
                    MessageDigest.getInstance("SHA-256").digest(it).useWiped(::encodeHex)
                }
            val boot = Settings.Global.getInt(application.contentResolver, Settings.Global.BOOT_COUNT)
            check(boot >= 0)
            val data = application.dataDir.canonicalFile
            check(data.isAbsolute && data == File(app.dataDir).canonicalFile &&
                data.path.none { it.code < 0x20 || it.code == 0x7f })
            val volume = AndroidNativeStorageVolume.uuidForPath(application, File(data, "no_backup")).toString()
            return Observation(uid, target, volume, boot, data.path, app.sourceDir,
                AndroidNativeApplicationMetadata.versionCode(installed), installed.lastUpdateTime)
        }
    }
}

internal val ANDROID_CLIENT_UUID_V1: Regex get() = CLIENT_JOURNAL_UUID_V1

