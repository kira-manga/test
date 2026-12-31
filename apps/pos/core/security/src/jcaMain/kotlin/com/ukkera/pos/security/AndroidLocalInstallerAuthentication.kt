package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.SecretKey
import javax.crypto.spec.PBEKeySpec
import javax.security.auth.Destroyable

/** Actual separate installer credentials; never a branch CredentialBinding or employee login. */
internal class AndroidLocalInstallerAuthentication(
    private val environment: SelfOwnedOriginalEnvironment,
    private val registry: LocalProvisionerRegistryStore,
    private val keys: LocalProvisionerNativeKeys,
    private val work: AndroidOwnedInstallationWork,
    private val headIssuance: AndroidLocalCompanyIssuanceGate? = null,
) {
    private val originalAllocationPreparation = AtomicReference<OriginalAllocationPreparation?>(null)
    private val headCredentialPreparation = AtomicReference<HeadCredentialPreparation?>(null)

    fun createFoundingInstaller(secret: CharArray): LocalProvisionerInstallerV1 =
        withFoundingInstaller(secret) { original, salt, verifier ->
            LocalProvisionerInstallerV1(original.installerId, original.facts.responsiblePersonName,
                original.facts.installerLogin, 0L, 0L, true, SelfOwnedOctetsV1(salt), SelfOwnedOctetsV1(verifier),
                0, null, environment.bootCount, work.clock(), 0L)
        }

    fun prepareFoundingInstaller(secret: CharArray): AndroidLocalFoundingVerifier =
        withFoundingInstaller(secret) { _, salt, verifier ->
            AndroidLocalFoundingVerifier(salt, verifier, environment.bootCount, work.clock())
        }

    private fun <T> withFoundingInstaller(secret: CharArray,
        use: (SelfOwnedBootstrapV1, ByteArray, ByteArray) -> T): T {
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        environment.requireCurrent()
        val original = registry.bootstrapRecord() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        if (!original.complete() || original.enrollmentStarted || registry.readState(keys) != null) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
        }
        val salt = AndroidP256Primitives.randomBytes(32)
        val verifier = try { derive(secret, original, original.installerId, 0L, salt) }
        catch (failure: Throwable) { salt.fill(0); throw failure }
        try {
            environment.requireCurrent()
            return use(original, salt, verifier)
        } finally { salt.fill(0); verifier.fill(0) }
    }

    /** Durable reservation/readback completes before derivation is admitted. No password is
     * retained by this result, and cancellation never resets the already retained penalty. */
    fun reserveOriginalAllocation(action: LocalProvisionerPendingAction, login: String): ReservedOriginalAllocation {
        try { selfOwnedLogin(login) } catch (_: IllegalArgumentException) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        }
        environment.requireCurrent()
        if (originalAllocationPreparation.get() != null) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        val allocationId = action.originalId
        val original = registry.bootstrapRecord() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        var state = registry.readState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        requireIssuance(state, allocationId)
        var account = state.installers.single()
        if (!account.enabled) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        val now = work.clock()
        if (account.throttleBoot > environment.bootCount) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (account.throttleBoot < environment.bootCount) {
            // elapsedRealtime cannot compare across boots. Re-arm the ENTIRE retained cooldown;
            // a prior unfinished reservation already counts as failure and is not forgiven.
            val normalized = account.copy(throttleBoot = environment.bootCount, reservationId = null,
                nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(now, account.cooldownMillis))
            state = registry.retainState(state.replaceInstaller(normalized), keys)
            account = state.installers.single()
            if (account.cooldownMillis > 0L) selfOwnedFail(SelfOwnedInstallationFailureV1.THROTTLED)
        }
        if (work.clock() < account.nextAllowedElapsedMillis) selfOwnedFail(SelfOwnedInstallationFailureV1.THROTTLED)
        val failures = localNativeCredentialNextFailureCount(account.failedAttempts)
        val cooldown = localNativeCredentialFailureDelayMillis(failures)
        val reservation = AndroidP256Primitives.newId()
        val reserved = account.copy(failedAttempts = failures, reservationId = reservation,
            throttleBoot = environment.bootCount, cooldownMillis = cooldown,
            nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), cooldown))
        state = registry.retainState(state.replaceInstaller(reserved), keys)
        account = state.installers.single()
        if (account.reservationId != reservation) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val salt = account.salt.copyBytes()
        val expected = try { account.verifier.copyBytes() } catch (failure: Throwable) { salt.fill(0); throw failure }
        var scratch: AndroidLocalFoundingVerifier? = null
        var prepared: ReservedOriginalAllocation? = null
        try {
            scratch = AndroidLocalFoundingVerifier(salt, expected, environment.bootCount, work.clock())
            prepared = ReservedOriginalAllocation(original, action, account.installerId, account.credentialRevision,
                account.delegationRevision, reservation, login, state.revision, scratch)
            if (!originalAllocationPreparation.compareAndSet(null, prepared)) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
            return prepared
        } catch (failure: Throwable) {
            prepared?.let { originalAllocationPreparation.compareAndSet(it, null) }
            scratch?.clear(); throw failure
        } finally { salt.fill(0); expected.fill(0) }
    }

    /** Read/derive only, under its own ordinary admission. This disposable verifier is NOT
     * an approval; final native work must consume it once and authenticate fresh state. */
    fun deriveOriginalAllocation(prepared: ReservedOriginalAllocation, secret: CharArray): DerivedOriginalAllocation {
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        if (originalAllocationPreparation.get() !== prepared) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        environment.requireCurrent()
        val current = registry.readState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        requireReservedOriginalAllocation(prepared, current)
        val salt = prepared.expected.copyIntoAccount { salt, _ -> salt.copyOf() }
        var actual: ByteArray? = null
        var reservedCopy: ReservedOriginalAllocation? = null
        var verifier: AndroidLocalFoundingVerifier? = null
        var derived: DerivedOriginalAllocation? = null
        try {
            actual = derive(secret, prepared.original, prepared.installerId, prepared.credentialRevision, salt)
            environment.requireCurrent()
            if (registry.bootstrapRecord() !== prepared.original) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            reservedCopy = copyReservedOriginalAllocation(prepared)
            verifier = AndroidLocalFoundingVerifier(salt, actual, environment.bootCount, work.clock())
            derived = DerivedOriginalAllocation(reservedCopy, verifier)
            if (!originalAllocationPreparation.compareAndSet(prepared, derived)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            }
            return derived
        } catch (failure: Throwable) {
            derived?.let { originalAllocationPreparation.compareAndSet(it, null) }
            originalAllocationPreparation.compareAndSet(prepared, null)
            reservedCopy?.clear(); verifier?.clear(); throw failure
        } finally { prepared.clear(); salt.fill(0); actual?.fill(0) }
    }

    /** No approval crosses native operations. Completion, signing and final readback use the
     * final worker's deadline AND the unchanged original action expiry. */
    fun completeOriginalAllocation(prepared: DerivedOriginalAllocation): Approval {
        if (!originalAllocationPreparation.compareAndSet(prepared, null)) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        }
        try {
            environment.requireCurrent()
            val reserved = prepared.reservation
            val actionDeadline = reserved.action.expiresElapsedMillis
            val current = registry.readState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val checked = requireReservedOriginalAllocation(reserved, current)
            if (prepared.actual.boot != environment.bootCount || work.clock() >= actionDeadline) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            }
            val matched = prepared.actual.copyIntoAccount { salt, actual ->
                val expectedSalt = checked.salt.copyBytes()
                val expected = try { checked.verifier.copyBytes() }
                catch (failure: Throwable) { expectedSalt.fill(0); throw failure }
                try { AndroidP256Primitives.same(expectedSalt, salt) && AndroidP256Primitives.same(expected, actual) &&
                    reserved.login == checked.login }
                finally { expectedSalt.fill(0); expected.fill(0) }
            }
            val completed = if (matched) checked.copy(failedAttempts = 0, reservationId = null, cooldownMillis = 0L,
                nextAllowedElapsedMillis = work.clock()) else checked.copy(reservationId = null,
                nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), checked.cooldownMillis))
            val retained = registry.retainState(current.replaceInstaller(completed), keys)
            if (!matched) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
            work.requireActive()
            val expires = minOf(actionDeadline, work.currentDeadlineMillis())
            if (work.clock() >= expires) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            return Approval(this, reserved.allocationId, reserved.original.rootId, reserved.installerId, reserved.credentialRevision,
                reserved.delegationRevision, environment.bootCount, expires, retained.revision)
        } finally { prepared.clear() }
    }

    private fun requireReservedOriginalAllocation(prepared: ReservedOriginalAllocation,
        state: LocalProvisionerRegistryStateV1): LocalProvisionerInstallerV1 {
        environment.requireCurrent()
        if (registry.bootstrapRecord() !== prepared.original || prepared.expected.boot != environment.bootCount ||
            prepared.action.boot != environment.bootCount || work.clock() >= prepared.action.expiresElapsedMillis) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        }
        requireIssuance(state, prepared.allocationId)
        val checked = state.installers.single()
        if (state.revision < prepared.retainedRevision || !checked.enabled || checked.installerId != prepared.installerId ||
            checked.credentialRevision != prepared.credentialRevision || checked.delegationRevision != prepared.delegationRevision ||
            checked.reservationId != prepared.reservationId || checked.throttleBoot != environment.bootCount) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        }
        val sameCredential = prepared.expected.copyIntoAccount { salt, verifier ->
            val currentSalt = checked.salt.copyBytes()
            val currentVerifier = try { checked.verifier.copyBytes() }
            catch (failure: Throwable) { currentSalt.fill(0); throw failure }
            try { AndroidP256Primitives.same(currentSalt, salt) && AndroidP256Primitives.same(currentVerifier, verifier) }
            finally { currentSalt.fill(0); currentVerifier.fill(0) }
        }
        if (!sameCredential) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        work.requireActive()
        return checked
    }

    /** Bounded scratch-only transfers, called by task factories AFTER ordinary admission. */
    fun adoptOriginalAllocationReservation(prepared: ReservedOriginalAllocation): ReservedOriginalAllocation {
        val adopted = copyReservedOriginalAllocation(prepared)
        try {
            if (!originalAllocationPreparation.compareAndSet(prepared, adopted)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            }
            prepared.clear(); return adopted
        } catch (failure: Throwable) {
            originalAllocationPreparation.compareAndSet(adopted, null)
            adopted.clear(); throw failure
        }
    }

    fun adoptOriginalAllocationVerification(prepared: DerivedOriginalAllocation): DerivedOriginalAllocation {
        val reserved = copyReservedOriginalAllocation(prepared.reservation)
        var actual: AndroidLocalFoundingVerifier? = null
        var adopted: DerivedOriginalAllocation? = null
        try {
            actual = prepared.actual.copyForExecution()
            adopted = DerivedOriginalAllocation(reserved, actual)
            if (!originalAllocationPreparation.compareAndSet(prepared, adopted)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            }
            prepared.clear(); return adopted
        } catch (failure: Throwable) {
            adopted?.let { originalAllocationPreparation.compareAndSet(it, null) }
            reserved.clear(); actual?.clear(); throw failure
        }
    }

    private fun copyReservedOriginalAllocation(prepared: ReservedOriginalAllocation): ReservedOriginalAllocation {
        val expected = prepared.expected.copyForExecution()
        return try { ReservedOriginalAllocation(prepared.original, prepared.action, prepared.installerId,
            prepared.credentialRevision, prepared.delegationRevision, prepared.reservationId, prepared.login,
            prepared.retainedRevision, expected) }
        catch (failure: Throwable) { expected.clear(); throw failure }
    }

    /** Pure disposable-buffer cleanup. Never resets a reservation, penalty or native custody. */
    fun discardOriginalAllocationPreparation(prepared: OriginalAllocationPreparation) {
        originalAllocationPreparation.compareAndSet(prepared, null)
        prepared.clear()
    }

    internal sealed interface OriginalAllocationPreparation { fun clear() }

    internal class ReservedOriginalAllocation(val original: SelfOwnedBootstrapV1, val action: LocalProvisionerPendingAction,
        val installerId: DomainId, val credentialRevision: Long, val delegationRevision: Long, val reservationId: DomainId,
        val login: String, val retainedRevision: Long, val expected: AndroidLocalFoundingVerifier): OriginalAllocationPreparation {
        val allocationId: DomainId get() = action.originalId
        override fun clear() { expected.clear() }
        override fun toString(): String = "ReservedOriginalInstallerAllocation([REDACTED])"
    }

    internal class DerivedOriginalAllocation(val reservation: ReservedOriginalAllocation,
        val actual: AndroidLocalFoundingVerifier): OriginalAllocationPreparation {
        override fun clear() { reservation.clear(); actual.clear() }
        override fun toString(): String = "DerivedOriginalInstallerAllocation([REDACTED])"
    }

    /** Invocation-local result of actual verification; not a reusable public installer session. */
    internal class Approval internal constructor(
        internal val owner: AndroidLocalInstallerAuthentication,
        internal val allocationId: DomainId,
        internal val rootId: DomainId,
        internal val installerId: DomainId,
        internal val credentialRevision: Long,
        internal val delegationRevision: Long,
        internal val boot: Int,
        internal val expires: Long,
        internal val retainedRevision: Long,
    ) {
        override fun toString(): String = "LocalInstallerApproval([REDACTED])"
    }

    fun requireStillCurrent(approval: Approval, state: LocalProvisionerRegistryStateV1, allocationId: DomainId) {
        environment.requireCurrent()
        val original = registry.bootstrapRecord() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val account = state.installers.single()
        if (approval.owner !== this || approval.rootId != original.rootId || approval.allocationId != allocationId ||
            approval.boot != environment.bootCount || work.clock() >= approval.expires || state.revision < approval.retainedRevision ||
            account.installerId != approval.installerId || account.credentialRevision != approval.credentialRevision ||
            account.delegationRevision != approval.delegationRevision || !account.enabled || account.reservationId != null ||
            account.failedAttempts != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        requireIssuance(state, allocationId)
        work.requireActive()
    }

    private fun requireIssuance(state: LocalProvisionerRegistryStateV1, allocationId: DomainId) {
        if (!state.issuanceEnabled) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
        val allocation = state.allocations.singleOrNull { it.body.coordinates.allocationId == allocationId }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        if (allocation.phase == LocalProvisionerAllocationPhaseV1.GRANT_RETAINED) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        }
    }

    fun prepareFoundingHead(secret: CharArray): AndroidLocalFoundingVerifier {
        requireHeadIssuance(null)
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        environment.requireCurrent()
        val original = registry.companyBootstrapRecord() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
        if (!original.complete() || original.original.enrollmentStarted || registry.readState(keys) != null) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
        }
        val salt = AndroidP256Primitives.randomBytes(32)
        val verifier = try { deriveHead(secret, original, 0L, salt) }
        catch (failure: Throwable) { salt.fill(0); throw failure }
        return try {
            environment.requireCurrent(); work.requireActive(); requireHeadIssuance(null)
            AndroidLocalFoundingVerifier(salt, verifier, environment.bootCount, work.clock())
        } finally { salt.fill(0); verifier.fill(0) }
    }

    /**
     * Runs the two independent 600k-iteration PBKDF2-HMAC-SHA256 derivations (installer and head)
     * in parallel across two CPU cores while keeping all AndroidKeyStore HMAC tags and native
     * custody assertions strictly on the owned worker thread.
     */
    fun prepareFoundingInstallerAndHeadParallel(
        installerSecret: CharArray,
        headSecret: CharArray,
    ): Pair<AndroidLocalFoundingVerifier, AndroidLocalFoundingVerifier> {
        requireHeadIssuance(null)
        if (!selfOwnedPasswordInput(installerSecret) || !selfOwnedPasswordInput(headSecret)) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        }
        environment.requireCurrent()
        val original = registry.companyBootstrapRecord() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
        if (!original.complete() || original.original.enrollmentStarted || registry.readState(keys) != null) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
        }
        val installerSalt = AndroidP256Primitives.randomBytes(32)
        val headSalt = AndroidP256Primitives.randomBytes(32)
        var installerVerifier: ByteArray? = null
        var headVerifier: ByteArray? = null
        try {
            return jcaDeriveFoundingPbkdf2Parallel(
                factoryProvider = work.platform::passwordKeyFactory,
                threadName = "ukkera-android-pbkdf2-founding-head",
                installerSecret = installerSecret,
                installerSalt = installerSalt,
                headSecret = headSecret,
                headSalt = headSalt,
            ) { instRaw, headRaw ->
                val instMsg = selfOwnedEncode("separate-local-installer-verifier/v1") {
                    id(original.original.rootId); id(original.original.organizationId); id(original.original.companyId)
                    id(original.original.installerId)
                    id(original.original.key(SelfOwnedNativeKeyRoleV1.INSTALLER_PEPPER).keyId); long(0L)
                    int(SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS); string("PBKDF2-HMAC-SHA256/256")
                    field(installerSalt); field(instRaw)
                }
                installerVerifier = try { keys.installerTag(instMsg) } finally { instMsg.fill(0) }
                val headMsg = selfOwnedEncode("separate-local-company-head-verifier/v1") {
                    string("EXPLICIT_FRESH_COMPANY_AND_HEAD_V1")
                    id(original.original.rootId); id(original.original.organizationId); id(original.original.companyId)
                    id(original.headAuthorityId); id(original.headEnrollmentId)
                    id(original.key(LocalCompanyHeadKeyRoleV1.PEPPER).keyId); long(0L)
                    int(SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS); string("PBKDF2-HMAC-SHA256/256")
                    field(headSalt); field(headRaw)
                }
                headVerifier = try { keys.headTag(headMsg) } finally { headMsg.fill(0) }
                environment.requireCurrent(); work.requireActive(); requireHeadIssuance(null)
                val now = work.clock()
                val instObj = AndroidLocalFoundingVerifier(installerSalt, checkNotNull(installerVerifier), environment.bootCount, now)
                val headObj = try {
                    AndroidLocalFoundingVerifier(headSalt, checkNotNull(headVerifier), environment.bootCount, now)
                } catch (failure: Throwable) {
                    instObj.clear()
                    throw failure
                }
                instObj to headObj
            }
        } finally {
            installerSalt.fill(0)
            headSalt.fill(0)
            installerVerifier?.fill(0)
            headVerifier?.fill(0)
        }
    }

    /** The company-policy surface can still complete within one native invocation. */
    fun authenticateHeadAction(purpose: LocalCompanyHeadPurposeV1, originalActionId: DomainId,
        actionDigest: PayloadDigest, login: String, secret: CharArray, actionDeadline: Long): HeadApproval {
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        val reserved = reserveHeadCredential(purpose, originalActionId, actionDigest, login, actionDeadline)
        try {
            val derived = deriveHeadCredential(reserved, secret)
            try { return completeHeadCredential(derived) } finally { derived.discard() }
        } finally { reserved.discard() }
    }

    /** A verified reservation counts as a failure until the same attempt is completed. */
    fun reserveHeadCredential(purpose: LocalCompanyHeadPurposeV1, originalActionId: DomainId,
        actionDigest: PayloadDigest, login: String, actionDeadline: Long): ReservedHeadCredential {
        if (headCredentialPreparation.get() != null) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        requireHeadIssuance(purpose)
        try { selfOwnedLogin(login) } catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT) }
        environment.requireCurrent()
        if (work.clock() >= actionDeadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val original = registry.companyBootstrapRecord() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
        var state = registry.readCompanyState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        var account = state.head
        requireHeadPurpose(account, purpose)
        val now = work.clock()
        if (account.throttleBoot > environment.bootCount) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (account.throttleBoot < environment.bootCount) {
            val normalized = account.copy(throttleBoot = environment.bootCount, reservationId = null,
                nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(now, account.cooldownMillis))
            state = registry.retainCompanyState(state.next(head = normalized), keys)
            account = state.head
            if (account.cooldownMillis > 0L) selfOwnedFail(SelfOwnedInstallationFailureV1.THROTTLED)
        }
        if (work.clock() < account.nextAllowedElapsedMillis) selfOwnedFail(SelfOwnedInstallationFailureV1.THROTTLED)
        val failures = localNativeCredentialNextFailureCount(account.failedAttempts)
        val delay = localNativeCredentialFailureDelayMillis(failures)
        val reservation = AndroidP256Primitives.newId()
        val reserved = account.copy(failedAttempts = failures, reservationId = reservation,
            throttleBoot = environment.bootCount, cooldownMillis = delay, nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), delay))
        state = registry.retainCompanyState(state.next(head = reserved), keys)
        account = state.head
        if (account.reservationId != reservation) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val prepared = ReservedHeadCredential(this, original, purpose, originalActionId,
            actionDigest, login, actionDeadline, account, state.original.revision)
        if (!headCredentialPreparation.compareAndSet(null, prepared)) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        return prepared
    }

    /** Read-only credential work. Its result cannot sign or authorize anything. */
    fun deriveHeadCredential(reserved: ReservedHeadCredential, secret: CharArray): DerivedHeadCredential {
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        if (headCredentialPreparation.get() !== reserved) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val current = registry.readCompanyState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val account = requireReservedHeadCredential(reserved, current)
        val salt = account.salt.copyBytes()
        val expected = try { account.verifier.copyBytes() } catch (failure: Throwable) { salt.fill(0); throw failure }
        val actual = try { deriveHead(secret, reserved.original, account.credentialRevision, salt) }
        catch (failure: Throwable) { salt.fill(0); expected.fill(0); throw failure }
        val matched = try { AndroidP256Primitives.same(expected, actual) && reserved.login == account.login }
        finally { salt.fill(0); expected.fill(0); actual.fill(0) }
        environment.requireCurrent()
        requireHeadIssuance(reserved.purpose)
        if (work.clock() >= reserved.actionDeadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val derived = DerivedHeadCredential(reserved, matched)
        if (!headCredentialPreparation.compareAndSet(reserved, derived)) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        }
        return derived
    }

    /** Only the final admitted worker can consume the credential result and mint an approval. */
    fun completeHeadCredential(derived: DerivedHeadCredential): HeadApproval {
        if (!headCredentialPreparation.compareAndSet(derived, null)) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val reserved = derived.reservation
        val retained = registry.updateCompanyState(keys) { current ->
            val checked = requireReservedHeadCredential(reserved, current)
            val completed = if (derived.matched) checked.copy(failedAttempts = 0, reservationId = null, cooldownMillis = 0L,
                nextAllowedElapsedMillis = work.clock()) else checked.copy(reservationId = null,
                nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), checked.cooldownMillis))
            current.next(head = completed)
        }
        if (!derived.matched) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        work.requireActive()
        requireHeadIssuance(reserved.purpose)
        val expires = minOf(reserved.actionDeadline, work.currentDeadlineMillis())
        if (work.clock() >= expires) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val original = reserved.original
        val account = retained.head
        return HeadApproval(this, reserved.purpose, reserved.originalActionId, reserved.actionDigest,
            original.original.rootId, original.headAuthorityId, original.headEnrollmentId, account.accountRevision,
            account.credentialRevision, account.purposeRevision(reserved.purpose),
            original.key(headKeyRole(reserved.purpose)).keyRevision, environment.bootCount, expires,
            reserved.actionDeadline, retained.original.revision)
    }

    private fun requireReservedHeadCredential(reserved: ReservedHeadCredential,
        state: LocalCompanyAuthorityStateV1): LocalCompanyHeadAccountV1 {
        environment.requireCurrent()
        requireHeadIssuance(reserved.purpose)
        if (registry.companyBootstrapRecord() !== reserved.original || work.clock() >= reserved.actionDeadline ||
            state.original.revision < reserved.retainedRevision) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        }
        val checked = state.head
        requireHeadPurpose(checked, reserved.purpose)
        if (checked != reserved.account || checked.reservationId == null || checked.throttleBoot != environment.bootCount) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        }
        return checked
    }

    internal sealed interface HeadCredentialPreparation {
        fun discard()
    }

    internal class ReservedHeadCredential(
        private val owner: AndroidLocalInstallerAuthentication,
        val original: LocalCompanyAuthorityBootstrapV1,
        val purpose: LocalCompanyHeadPurposeV1,
        val originalActionId: DomainId,
        val actionDigest: PayloadDigest,
        val login: String,
        val actionDeadline: Long,
        val account: LocalCompanyHeadAccountV1,
        val retainedRevision: Long,
    ) : HeadCredentialPreparation {
        override fun discard() { owner.headCredentialPreparation.compareAndSet(this, null) }
        override fun toString(): String = "ReservedHeadCredential([REDACTED])"

        fun discardDerived(derived: DerivedHeadCredential) {
            owner.headCredentialPreparation.compareAndSet(derived, null)
        }
    }

    internal class DerivedHeadCredential(val reservation: ReservedHeadCredential, val matched: Boolean) : HeadCredentialPreparation {
        override fun discard() = reservation.discardDerived(this)
        override fun toString(): String = "DerivedHeadCredential([REDACTED])"
    }

    private class AuthenticatedNamedHead(
        val original: LocalCompanyAuthorityBootstrapV1,
        val accountRevision: Long,
        val credentialRevision: Long,
        val boot: Int,
        val expires: Long,
        val retainedRevision: Long,
    )

    private fun authenticateNamedHead(
        login: String,
        secret: CharArray,
        preCheck: () -> Unit,
        stateCheck: (LocalCompanyAuthorityStateV1) -> Unit = { state ->
            if (!state.head.enabled) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
        },
        useUpdateCompanyState: Boolean = false,
        resolveExpires: () -> Long,
    ): AuthenticatedNamedHead {
        requireHeadIssuance(null)
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        try { selfOwnedLogin(login) } catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT) }
        environment.requireCurrent()
        preCheck()
        val original = registry.companyBootstrapRecord() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
        var state = registry.readCompanyState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        stateCheck(state)
        var account = state.head
        val now = work.clock()
        if (account.throttleBoot > environment.bootCount) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (account.throttleBoot < environment.bootCount) {
            state = registry.retainCompanyState(state.next(head = account.copy(throttleBoot = environment.bootCount,
                reservationId = null, nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(now, account.cooldownMillis))), keys)
            account = state.head
            if (useUpdateCompanyState) stateCheck(state)
            if (account.cooldownMillis > 0L) selfOwnedFail(SelfOwnedInstallationFailureV1.THROTTLED)
        }
        if (work.clock() < account.nextAllowedElapsedMillis) selfOwnedFail(SelfOwnedInstallationFailureV1.THROTTLED)
        val failures = localNativeCredentialNextFailureCount(account.failedAttempts)
        val delay = localNativeCredentialFailureDelayMillis(failures)
        val reservation = AndroidP256Primitives.newId()
        state = if (useUpdateCompanyState) {
            registry.updateCompanyState(keys) { before ->
                stateCheck(before)
                val currentHead = before.head
                if (currentHead != account) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                before.next(head = currentHead.copy(failedAttempts = failures, reservationId = reservation,
                    throttleBoot = environment.bootCount, cooldownMillis = delay,
                    nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), delay)))
            }
        } else {
            registry.retainCompanyState(state.next(head = account.copy(failedAttempts = failures,
                reservationId = reservation, throttleBoot = environment.bootCount, cooldownMillis = delay,
                nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), delay))), keys)
        }
        account = state.head
        if (useUpdateCompanyState) stateCheck(state)
        if (account.reservationId != reservation) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val salt = account.salt.copyBytes(); val expected = account.verifier.copyBytes()
        val actual = try { deriveHead(secret, original, account.credentialRevision, salt) }
        catch (failure: Throwable) { salt.fill(0); expected.fill(0); throw failure }
        val matched = try { AndroidP256Primitives.same(expected, actual) && login == account.login }
        finally { salt.fill(0); expected.fill(0); actual.fill(0) }
        environment.requireCurrent(); requireHeadIssuance(null)
        fun completeOn(current: LocalCompanyAuthorityStateV1): LocalCompanyAuthorityStateV1 {
            if (useUpdateCompanyState) stateCheck(current)
            val checked = current.head
            if (!checked.enabled || checked.headAuthorityId != account.headAuthorityId || checked.headEnrollmentId != account.headEnrollmentId ||
                checked.accountRevision != account.accountRevision || checked.credentialRevision != account.credentialRevision ||
                checked.salt != account.salt || checked.verifier != account.verifier || checked.reservationId != reservation ||
                checked.throttleBoot != environment.bootCount) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
            val completed = if (matched) checked.copy(failedAttempts = 0, reservationId = null, cooldownMillis = 0L,
                nextAllowedElapsedMillis = work.clock()) else checked.copy(reservationId = null,
                nextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(work.clock(), checked.cooldownMillis))
            return current.next(head = completed)
        }
        val retained = if (useUpdateCompanyState) {
            registry.updateCompanyState(keys, ::completeOn)
        } else {
            val current = registry.readCompanyState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            registry.retainCompanyState(completeOn(current), keys)
        }
        if (!matched) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        work.requireActive(); requireHeadIssuance(null)
        if (useUpdateCompanyState) stateCheck(retained)
        val expires = resolveExpires()
        if (work.clock() >= expires) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        return AuthenticatedNamedHead(original, account.accountRevision, account.credentialRevision,
            environment.bootCount, expires, retained.original.revision)
    }

    private fun requireNamedHeadStillCurrent(
        owner: AndroidLocalInstallerAuthentication,
        approvalActionId: DomainId,
        approvalDigest: PayloadDigest,
        rootId: DomainId,
        headAuthorityId: DomainId,
        headEnrollmentId: DomainId,
        accountRevision: Long,
        credentialRevision: Long,
        boot: Int,
        expires: Long,
        retainedRevision: Long,
        state: LocalCompanyAuthorityStateV1,
        originalActionId: DomainId,
        actionDigest: PayloadDigest,
    ) {
        environment.requireCurrent(); requireHeadIssuance(null)
        val original = registry.companyBootstrapRecord() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val account = state.head
        if (owner !== this || approvalActionId != originalActionId || approvalDigest != actionDigest ||
            rootId != original.original.rootId || headAuthorityId != original.headAuthorityId ||
            headEnrollmentId != original.headEnrollmentId || accountRevision != account.accountRevision ||
            credentialRevision != account.credentialRevision || boot != environment.bootCount ||
            work.clock() >= expires || state.original.revision < retainedRevision || !account.enabled ||
            account.reservationId != null || account.failedAttempts != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        work.requireActive(); requireHeadIssuance(null)
    }

    /** Explicit new business ceremony: authenticate the named head, without borrowing either V1 purpose. */
    fun authenticateBusinessPublicationAction(originalActionId: DomainId, actionDigest: PayloadDigest,
        login: String, secret: CharArray, actionDeadline: Long): BusinessPublicationHeadApproval {
        val auth = authenticateNamedHead(
            login = login,
            secret = secret,
            preCheck = { if (work.clock() >= actionDeadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            resolveExpires = { minOf(actionDeadline, work.currentDeadlineMillis()) },
        )
        return BusinessPublicationHeadApproval(this, originalActionId, actionDigest, auth.original.original.rootId,
            auth.original.headAuthorityId, auth.original.headEnrollmentId, auth.accountRevision, auth.credentialRevision,
            auth.boot, auth.expires, auth.retainedRevision)
    }

    internal class BusinessPublicationHeadApproval internal constructor(
        internal val owner: AndroidLocalInstallerAuthentication,
        internal val originalActionId: DomainId,
        internal val actionDigest: PayloadDigest,
        internal val rootId: DomainId,
        internal val headAuthorityId: DomainId,
        internal val headEnrollmentId: DomainId,
        internal val accountRevision: Long,
        internal val credentialRevision: Long,
        internal val boot: Int,
        internal val expires: Long,
        internal val retainedRevision: Long,
    ) {
        override fun toString(): String = "BusinessPublicationHeadApproval([REDACTED])"
    }

    fun requireBusinessPublicationStillCurrent(approval: BusinessPublicationHeadApproval, state: LocalCompanyAuthorityStateV1,
        originalActionId: DomainId, actionDigest: PayloadDigest) = requireNamedHeadStillCurrent(
        approval.owner, approval.originalActionId, approval.actionDigest, approval.rootId, approval.headAuthorityId,
        approval.headEnrollmentId, approval.accountRevision, approval.credentialRevision, approval.boot, approval.expires,
        approval.retainedRevision, state, originalActionId, actionDigest,
    )

    /** Explicit new employee ceremony: authenticate the named head, without borrowing business or either V1 purpose. */
    fun authenticateEmployeeEnrollmentAction(originalActionId: DomainId, actionDigest: PayloadDigest,
        login: String, secret: CharArray, actionDeadline: Long): EmployeeEnrollmentHeadApproval {
        val auth = authenticateNamedHead(
            login = login,
            secret = secret,
            preCheck = { if (work.clock() >= actionDeadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            resolveExpires = { actionDeadline },
        )
        return EmployeeEnrollmentHeadApproval(this, originalActionId, actionDigest, auth.original.original.rootId,
            auth.original.headAuthorityId, auth.original.headEnrollmentId, auth.accountRevision, auth.credentialRevision,
            auth.boot, auth.expires, auth.retainedRevision)
    }

    internal class EmployeeEnrollmentHeadApproval internal constructor(
        internal val owner: AndroidLocalInstallerAuthentication,
        internal val originalActionId: DomainId,
        internal val actionDigest: PayloadDigest,
        internal val rootId: DomainId,
        internal val headAuthorityId: DomainId,
        internal val headEnrollmentId: DomainId,
        internal val accountRevision: Long,
        internal val credentialRevision: Long,
        internal val boot: Int,
        internal val expires: Long,
        internal val retainedRevision: Long,
    ) {
        override fun toString(): String = "EmployeeEnrollmentHeadApproval([REDACTED])"
    }

    fun requireEmployeeEnrollmentStillCurrent(approval: EmployeeEnrollmentHeadApproval, state: LocalCompanyAuthorityStateV1,
        originalActionId: DomainId, actionDigest: PayloadDigest) = requireNamedHeadStillCurrent(
        approval.owner, approval.originalActionId, approval.actionDigest, approval.rootId, approval.headAuthorityId,
        approval.headEnrollmentId, approval.accountRevision, approval.credentialRevision, approval.boot, approval.expires,
        approval.retainedRevision, state, originalActionId, actionDigest,
    )

    /** Explicit new employee-policy ceremony: authenticate the named head, without borrowing business, enrollment or either V1 purpose. */
    fun authenticateEmployeePolicyActivationAction(originalActionId: DomainId, actionDigest: PayloadDigest,
        login: String, secret: CharArray, actionDeadline: Long): EmployeePolicyActivationHeadApproval {
        val auth = authenticateNamedHead(
            login = login,
            secret = secret,
            preCheck = { if (work.clock() >= actionDeadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) },
            resolveExpires = { actionDeadline },
        )
        return EmployeePolicyActivationHeadApproval(this, originalActionId, actionDigest, auth.original.original.rootId,
            auth.original.headAuthorityId, auth.original.headEnrollmentId, auth.accountRevision, auth.credentialRevision,
            auth.boot, auth.expires, auth.retainedRevision)
    }

    internal class EmployeePolicyActivationHeadApproval internal constructor(
        internal val owner: AndroidLocalInstallerAuthentication,
        internal val originalActionId: DomainId,
        internal val actionDigest: PayloadDigest,
        internal val rootId: DomainId,
        internal val headAuthorityId: DomainId,
        internal val headEnrollmentId: DomainId,
        internal val accountRevision: Long,
        internal val credentialRevision: Long,
        internal val boot: Int,
        internal val expires: Long,
        internal val retainedRevision: Long,
    ) {
        override fun toString(): String = "EmployeePolicyActivationHeadApproval([REDACTED])"
    }

    fun requireEmployeePolicyActivationStillCurrent(approval: EmployeePolicyActivationHeadApproval, state: LocalCompanyAuthorityStateV1,
        originalActionId: DomainId, actionDigest: PayloadDigest) = requireNamedHeadStillCurrent(
        approval.owner, approval.originalActionId, approval.actionDigest, approval.rootId, approval.headAuthorityId,
        approval.headEnrollmentId, approval.accountRevision, approval.credentialRevision, approval.boot, approval.expires,
        approval.retainedRevision, state, originalActionId, actionDigest,
    )

    // BEGIN isolated device-pairing head authority V1 (old ceremonies stay unchanged).
    /** NEW explicit named-head consent, not an enrollment/business/D7 purpose grant.
     * The actual native participant has already forced THIS full one-action consent intent.
     * It is authenticated here using the genuine named head's credential and account-wide
     * retained throttle. A consent intent alone, or a matching old purpose, is not approval. */
    fun authenticateDevicePairingAction(record: NativeDevicePairingRecordV1, login: String,
        secret: CharArray): DevicePairingHeadApproval {
        val auth = authenticateNamedHead(
            login = login,
            secret = secret,
            preCheck = {
                if (record.phase != LocalDevicePairingPhase.HEAD_CONSENT_INTENT) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
            },
            stateCheck = { requireDevicePairingConsent(record, it) },
            useUpdateCompanyState = true,
            resolveExpires = { requireNotNull(record.consent).deadlineElapsedMillis },
        )
        val consent = requireNotNull(record.consent)
        return DevicePairingHeadApproval(this, record.body, requireNotNull(record.possession), consent,
            consent.actionDigest, auth.original.original.rootId, auth.original.headAuthorityId, auth.original.headEnrollmentId,
            auth.accountRevision, auth.credentialRevision, auth.boot, auth.expires, auth.retainedRevision)
    }

    /** Invocation-local, fully action-specific result of REAL credential verification.
     * Full immutable body includes original root/head/native cut, requested device/key/point,
     * exact definition/request/census, nonce and challenge deadline. No generic head session. */
    internal class DevicePairingHeadApproval internal constructor(
        internal val owner: AndroidLocalInstallerAuthentication,
        internal val body: NativeDevicePairingBodyV1,
        internal val possession: SelfOwnedOctetsV1,
        internal val consent: NativeDevicePairingConsentV1,
        internal val actionDigest: PayloadDigest,
        internal val rootId: DomainId,
        internal val headAuthorityId: DomainId,
        internal val headEnrollmentId: DomainId,
        internal val accountRevision: Long,
        internal val credentialRevision: Long,
        internal val boot: Int,
        internal val expires: Long,
        internal val retainedRevision: Long,
    ) {
        override fun toString(): String = "DevicePairingHeadApproval([REDACTED])"
    }

    fun requireDevicePairingStillCurrent(approval: DevicePairingHeadApproval, state: LocalCompanyAuthorityStateV1,
        record: NativeDevicePairingRecordV1) {
        environment.requireCurrent(); requireHeadIssuance(null)
        requireDevicePairingConsent(record, state)
        val original = registry.companyBootstrapRecord() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val account = state.head
        if (approval.owner !== this || approval.body != record.body || approval.possession != record.possession ||
            approval.consent != record.consent || approval.actionDigest != record.consent.actionDigest ||
            approval.rootId != original.original.rootId || approval.headAuthorityId != original.headAuthorityId ||
            approval.headEnrollmentId != original.headEnrollmentId || approval.accountRevision != account.accountRevision ||
            approval.credentialRevision != account.credentialRevision || approval.boot != environment.bootCount ||
            work.clock() >= approval.expires || approval.expires > requireNotNull(record.consent).deadlineElapsedMillis ||
            state.original.revision < approval.retainedRevision || !account.enabled || account.reservationId != null ||
            account.failedAttempts != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        record.approvedHead?.let {
            if (it.accountRevision != approval.accountRevision || it.credentialRevision != approval.credentialRevision ||
                it.retainedRevision != approval.retainedRevision || it.osBootCount != approval.boot ||
                it.deadlineElapsedMillis != approval.expires) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        }
        work.requireActive(); requireHeadIssuance(null)
    }

    /** Independent registry/root/head/proof join, not a supplied consent/current callback. */
    private fun requireDevicePairingConsent(record: NativeDevicePairingRecordV1, state: LocalCompanyAuthorityStateV1) {
        verifyDevicePairingConsentCore(
            record = record,
            state = SelfOwnedCompanyStateView.of(state),
            environment = environment,
            work = work,
            requireIssuance = { requireHeadIssuance(null) },
            readDevicePairings = { registry.readDevicePairings(keys) },
            companyOriginal = { registry.companyBootstrapRecord()?.let { SelfOwnedCompanyBootstrapView.of(it) } },
            rootFingerprint = { AndroidP256Primitives.rootFingerprint(keys.rootBody()) },
        )
    }

    /** Independent original/head/ledger join for explicit unsigned DATA disposition only.
     * No password/cancellation approval is inferred; no expired consent or old cut is used.
     * An outstanding genuine credential reservation is UNKNOWN and is never cleared here. */
    fun requireDevicePairingKnownUnsigned(record: NativeDevicePairingRecordV1): LocalCompanyAuthorityStateV1 =
        verifyDevicePairingKnownUnsignedCore(
            record = record,
            environment = environment,
            work = work,
            requireIssuance = { requireHeadIssuance(null) },
            readDevicePairings = { registry.readDevicePairings(keys) },
            companyOriginal = { registry.companyBootstrapRecord()?.let { SelfOwnedCompanyBootstrapView.of(it) } },
            companyState = { registry.readCompanyState(keys)?.let { SelfOwnedCompanyStateView.of(it) } },
            rootFingerprint = { AndroidP256Primitives.rootFingerprint(keys.rootBody()) },
        ).source as LocalCompanyAuthorityStateV1
    // END isolated device-pairing head authority V1.

    internal class HeadApproval internal constructor(
        internal val owner: AndroidLocalInstallerAuthentication,
        internal val purpose: LocalCompanyHeadPurposeV1,
        internal val originalActionId: DomainId,
        internal val actionDigest: PayloadDigest,
        internal val rootId: DomainId,
        internal val headAuthorityId: DomainId,
        internal val headEnrollmentId: DomainId,
        internal val accountRevision: Long,
        internal val credentialRevision: Long,
        internal val purposeRevision: Long,
        internal val keyRevision: Long,
        internal val boot: Int,
        internal val expires: Long,
        internal val actionDeadline: Long,
        internal val retainedRevision: Long,
    ) {
        private var installationAttemptId: DomainId? = null
        internal fun bindInstallationAttempt(id: DomainId) {
            if (purpose != LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE ||
                installationAttemptId != null && installationAttemptId != id) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
            installationAttemptId = id
        }
        override fun toString(): String = "LocalCompanyHeadApproval([REDACTED])"
    }

    fun requireHeadStillCurrent(approval: HeadApproval, state: LocalCompanyAuthorityStateV1,
        purpose: LocalCompanyHeadPurposeV1, originalActionId: DomainId, actionDigest: PayloadDigest) {
        environment.requireCurrent(); requireHeadIssuance(purpose)
        val original = registry.companyBootstrapRecord() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val account = state.head
        if (approval.owner !== this || approval.purpose != purpose || approval.originalActionId != originalActionId ||
            approval.actionDigest != actionDigest || approval.rootId != original.original.rootId ||
            approval.headAuthorityId != original.headAuthorityId || approval.headEnrollmentId != original.headEnrollmentId ||
            approval.accountRevision != account.accountRevision || approval.credentialRevision != account.credentialRevision ||
            approval.purposeRevision != account.purposeRevision(purpose) || approval.keyRevision != original.key(headKeyRole(purpose)).keyRevision ||
            approval.boot != environment.bootCount || approval.expires > approval.actionDeadline ||
            work.clock() >= approval.expires || state.original.revision < approval.retainedRevision ||
            account.reservationId != null || account.failedAttempts != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        requireHeadPurpose(account, purpose); work.requireActive(); requireHeadIssuance(purpose)
    }

    private fun requireHeadIssuance(purpose: LocalCompanyHeadPurposeV1?) {
        val original = headIssuance ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        original.requireIssuance(purpose)
    }

    private fun requireHeadPurpose(account: LocalCompanyHeadAccountV1, purpose: LocalCompanyHeadPurposeV1) {
        if (!account.purposeEnabled(purpose)) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
    }

    private fun headKeyRole(purpose: LocalCompanyHeadPurposeV1): LocalCompanyHeadKeyRoleV1 = when (purpose) {
        LocalCompanyHeadPurposeV1.POLICY_PUBLISH -> LocalCompanyHeadKeyRoleV1.POLICY
        LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE -> LocalCompanyHeadKeyRoleV1.INSTALLATION
    }

    private fun derive(secret: CharArray, original: SelfOwnedBootstrapV1, installer: DomainId,
        credentialRevision: Long, salt: ByteArray): ByteArray = withDerivedMaterial(secret, salt) { bytes ->
        // Legacy installer framing is byte-for-byte unchanged.
        val message = selfOwnedEncode("separate-local-installer-verifier/v1") {
            id(original.rootId); id(original.organizationId); id(original.companyId); id(installer)
            id(original.key(SelfOwnedNativeKeyRoleV1.INSTALLER_PEPPER).keyId); long(credentialRevision)
            int(SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS); string("PBKDF2-HMAC-SHA256/256")
            field(salt); field(bytes)
        }
        try { keys.installerTag(message) } finally { message.fill(0) }
    }

    private fun deriveHead(secret: CharArray, original: LocalCompanyAuthorityBootstrapV1,
        credentialRevision: Long, salt: ByteArray): ByteArray = withDerivedMaterial(secret, salt) { bytes ->
        val message = selfOwnedEncode("separate-local-company-head-verifier/v1") {
            string("EXPLICIT_FRESH_COMPANY_AND_HEAD_V1")
            id(original.original.rootId); id(original.original.organizationId); id(original.original.companyId)
            id(original.headAuthorityId); id(original.headEnrollmentId)
            id(original.key(LocalCompanyHeadKeyRoleV1.PEPPER).keyId); long(credentialRevision)
            int(SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS); string("PBKDF2-HMAC-SHA256/256")
            field(salt); field(bytes)
        }
        try { keys.headTag(message) } finally { message.fill(0) }
    }

    /** Private mechanical KDF reuse, never a caller-provided authenticator or serialization port. */
    private fun withDerivedMaterial(secret: CharArray, salt: ByteArray, use: (ByteArray) -> ByteArray): ByteArray {
        val specification = PBEKeySpec(secret, salt, SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS, 256)
        var material: SecretKey? = null
        var derived: ByteArray? = null
        try {
            val factory = work.platform.passwordKeyFactory()
            try { work.platform.info("Credential derivation phase: factory-returned") }
            catch (_: Throwable) { /* diagnostics do not change the original result */ }
            val created = factory.generateSecret(specification)
            material = created
            val bytes = requireNotNull(created.encoded)
            derived = bytes
            if (bytes.size != 32) selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            try { work.platform.info("Credential derivation phase: derivation-returned") }
            catch (_: Throwable) { /* diagnostics do not change the original result */ }
            val result = use(bytes)
            try { work.platform.info("Credential derivation phase: pepper-tag-returned") }
            catch (_: Throwable) { /* diagnostics do not change the original result */ }
            return result
        } finally {
            specification.clearPassword(); derived?.fill(0)
            // JCA/provider immutable/internal copies cannot be promised wiped. No String is
            // constructed from the password; caller/owned arrays and exposed derivation copies clear.
            // SecretKey inherits Destroyable only from API 26; the interface itself exists
            // on older Android and the private legacy provider explicitly implements it.
            try { (material as? Destroyable)?.destroy() } catch (_: Exception) { /* best effort provider cleanup */ }
        }
    }


}

/** Same-helper monotone denial shared with its actual authenticator, never a verifier callback. */
internal class AndroidLocalCompanyIssuanceGate {
    private val all = AtomicBoolean(false)
    private val policy = AtomicBoolean(false)
    private val installation = AtomicBoolean(false)
    fun deny(purpose: LocalCompanyHeadPurposeV1?) {
        when (purpose) {
            null -> all.set(true)
            LocalCompanyHeadPurposeV1.POLICY_PUBLISH -> policy.set(true)
            LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE -> installation.set(true)
        }
    }
    fun denied(purpose: LocalCompanyHeadPurposeV1? = null): Boolean = all.get() || when (purpose) {
        null -> false
        LocalCompanyHeadPurposeV1.POLICY_PUBLISH -> policy.get()
        LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE -> installation.get()
    }
    fun requireIssuance(purpose: LocalCompanyHeadPurposeV1?) {
        if (denied(purpose)) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
    }
}
