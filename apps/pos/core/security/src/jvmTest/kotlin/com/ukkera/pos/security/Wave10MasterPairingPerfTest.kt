package com.ukkera.pos.security

import com.ukkera.pos.security.desktopseamv2.DesktopSeamV2Double
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Wave 10 Phase 2.6 performance & security-invariant regressions for desktop Master pairing:
 * 1. Verifies `REGISTRY`, `INSTALLER_PEPPER`, and `PEPPER` symmetric keys hit `verifiedSecrets`
 *    once proof-verified (eliminating repeated DPAPI/Keychain reads), fail closed on tampered
 *    proofs, and zero/reload cleanly on `clearTransientSessionMaterial()` / `clearVerifiedObservations()`.
 * 2. Verifies `VerifiedLedgerIdentity` stays warm across routine head-authentication throttle and
 *    `original.revision` bumps while still detecting and rejecting on-disk ledger tampering.
 */
class Wave10MasterPairingPerfTest {
    private val facts = SelfOwnedCompanyFactsV1(
        "Synthetic Perf Company",
        "Synthetic Person",
        "installer.perf",
        SelfOwnedKeyProtectionV1.OS_ISOLATED,
    )
    private val founding = LocalCompanyFoundingFactsV1(
        facts,
        "Synthetic Head",
        "head.perf",
        LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
        LocalCompanyHeadPurposeV1.entries.toSet(),
    )
    private val headSecret = "synthetic-head-pass-2026"
    private var counter = 0x500

    private fun id(): DomainId = DomainId("00000000-0000-4000-8000-%012x".format(counter++))
    private fun digest(c: Char): PayloadDigest = PayloadDigest(c.toString().repeat(64))

    private class CountingIdentityStore : JvmSecureIdentityStore {
        private val map = ConcurrentHashMap<String, ByteArray>()
        val readsByNamespace = ConcurrentHashMap<String, AtomicInteger>()

        fun resetCounts() {
            readsByNamespace.clear()
        }

        fun readsFor(namespace: String): Int = readsByNamespace[namespace]?.get() ?: 0

        override fun read(namespace: String): ByteArray? {
            readsByNamespace.computeIfAbsent(namespace) { AtomicInteger(0) }.incrementAndGet()
            return map[namespace]?.copyOf()
        }

        override fun putIfAbsent(namespace: String, value: ByteArray): ByteArray {
            val copy = value.copyOf()
            val prev = map.putIfAbsent(namespace, copy)
            return (prev ?: copy).copyOf()
        }

        override fun delete(namespace: String): Boolean {
            val removed = map.remove(namespace) ?: return false
            removed.fill(0)
            return true
        }
    }

    private class TestSecretStoreCustody(
        store: JvmSecureIdentityStore,
    ) : DesktopSecretStoreCustody(store) {
        private val p256 = ConcurrentHashMap<String, KeyPair>()

        override fun p256Point(alias: String): ByteArray? =
            p256[alias]?.let { JvmP256Primitives.point(it.public as ECPublicKey) }

        override fun createP256(alias: String): ByteArray {
            if (p256.containsKey(alias)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            val pair = KeyPairGenerator.getInstance("EC")
                .apply { initialize(ECGenParameterSpec("secp256r1")) }
                .generateKeyPair()
            p256[alias] = pair
            return JvmP256Primitives.point(pair.public as ECPublicKey)
        }

        override fun signP256(alias: String, message: ByteArray): ByteArray {
            val pair = p256[alias] ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            return JvmP256Primitives.sign(pair.private, message)
        }
    }

    @Test
    fun provisionerSymmetricKeysCacheAfterVerificationAndZeroOnClear() {
        val seam = DesktopSeamV2Double()
        val identityStore = CountingIdentityStore()
        val custody = TestSecretStoreCustody(identityStore)
        val keys = DesktopProvisionerKeysV2(
            seam.environment,
            seam.store,
            custody,
            SelfOwnedNativeSecurityV1.SOFTWARE,
        )
        val work = seam.openWork()
        try {
            val provisioner = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, keys, work)
            provisioner.completeNewCompanyAndHead(
                provisioner.prepareNewCompanyAndHead(founding),
                "synthetic-installer-pass".toCharArray(),
                headSecret.toCharArray(),
            )
        } finally {
            seam.closeWork(work)
        }

        val companyBootstrap = checkNotNull(seam.store.companyBootstrapRecordV2())
        val registryAlias = DesktopKeyAliases.provisioner(
            seam.environment.profile,
            companyBootstrap.original.key(SelfOwnedNativeKeyRoleV1.REGISTRY).keyId,
        )
        val installerPepperAlias = DesktopKeyAliases.provisioner(
            seam.environment.profile,
            companyBootstrap.original.key(SelfOwnedNativeKeyRoleV1.INSTALLER_PEPPER).keyId,
        )
        val headPepperAlias = DesktopKeyAliases.head(
            seam.environment.profile,
            companyBootstrap.key(LocalCompanyHeadKeyRoleV1.PEPPER).keyId,
        )
        val registryNs = "ukkera.desktop-master.aes.v2/$registryAlias"
        val installerPepperNs = "ukkera.desktop-master.hmac.v2/$installerPepperAlias"
        val headPepperNs = "ukkera.desktop-master.hmac.v2/$headPepperAlias"

        // Simulate cold reopen: clear all transient caches and counters.
        keys.clearVerifiedObservations()
        identityStore.resetCounts()

        val aad = "wave10-registry-aad".encodeToByteArray()
        val payload = "wave10-registry-payload".encodeToByteArray()
        val tagMessage = "wave10-tag-message".encodeToByteArray()

        val firstInstallerTag = keys.installerTag(tagMessage)
        val firstHeadTag = keys.headTag(tagMessage)
        var lastEnvelope: SelfOwnedRegistryEnvelopeV2? = null
        repeat(10) {
            val envelope = keys.sealRegistryV2(aad, payload)
            lastEnvelope = envelope
            val opened = keys.openRegistryV2(aad, envelope)
            assertContentEquals(payload, opened)
            assertContentEquals(firstInstallerTag, keys.installerTag(tagMessage))
            assertContentEquals(firstHeadTag, keys.headTag(tagMessage))
        }

        // Each symmetric key should hit the backing DPAPI/Keychain store exactly ONCE after verification.
        assertEquals(1, identityStore.readsFor(registryNs), "REGISTRY secret should be cached after initial verification")
        assertEquals(1, identityStore.readsFor(installerPepperNs), "INSTALLER_PEPPER should be cached after initial verification")
        assertEquals(1, identityStore.readsFor(headPepperNs), "PEPPER should be cached after initial verification")

        // Wrong proof must still fail closed even while verifiedSecrets is warm.
        val envelope = checkNotNull(lastEnvelope)
        assertFailsWith<SelfOwnedFailureV1> {
            custody.openAesWithCheckProof(
                registryAlias,
                ByteArray(32) { 0x5a },
                aad,
                envelope.nonce,
                envelope.ciphertext,
            )
        }

        // Clearing transient session material zeros and evicts verifiedSecrets, forcing a store reload.
        keys.clearVerifiedObservations()
        val reloaded = keys.openRegistryV2(aad, envelope)
        assertContentEquals(payload, reloaded)
        assertEquals(2, identityStore.readsFor(registryNs), "After clearVerifiedObservations, REGISTRY must reload from store")

        // Deleting the backing secret after clear must fail closed (no stale cached secret remains).
        keys.clearVerifiedObservations()
        assertTrue(identityStore.delete(registryNs))
        assertFailsWith<SelfOwnedFailureV1> {
            keys.openRegistryV2(aad, envelope)
        }
    }

    @Test
    fun verifiedLedgerIdentityStaysWarmAcrossHeadThrottleUpdatesAndRejectsTamper() {
        val seam = DesktopSeamV2Double()
        run {
            val work = seam.openWork()
            try {
                val p = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, seam.keys, work)
                p.completeNewCompanyAndHead(
                    p.prepareNewCompanyAndHead(founding),
                    "synthetic-installer-pass".toCharArray(),
                    headSecret.toCharArray(),
                )
            } finally {
                seam.closeWork(work)
            }
        }

        val bootstrap = checkNotNull(seam.store.companyBootstrapRecordV2())
        val enrollmentLedgerAad = SelfOwnedNativeCompanyLedgerWireV2.aad(
            SelfOwnedCompanyLedgerKindV2.EMPLOYEE_ENROLLMENTS,
            bootstrap,
        )
        val enrollmentLedgerDecrypts = AtomicInteger(0)
        val countingKeys = object : SelfOwnedCompanyNativeKeysV2 by seam.keys {
            override fun openRegistryV2(aad: ByteArray, envelope: SelfOwnedRegistryEnvelopeV2): ByteArray {
                if (aad.contentEquals(enrollmentLedgerAad)) {
                    enrollmentLedgerDecrypts.incrementAndGet()
                }
                return seam.keys.openRegistryV2(aad, envelope)
            }
        }

        val work = seam.openWork()
        try {
            val custody = SelfOwnedDesktopCompanyCustodyV2(
                seam.environment,
                seam.store,
                countingKeys,
                work,
                AndroidLocalCompanyIssuanceGate(),
            )
            fun <T> stage(block: (SelfOwnedDesktopCompanyCustodyV2) -> T): AndroidOwnedResult<T> = runBlocking {
                work.run {
                    object : AndroidOwnedTask<T> {
                        override fun execute(): T = block(custody)
                        override fun discard(value: T) = Unit
                        override fun clearInputs() = Unit
                    }
                }
            }

            val record = assertIs<AndroidOwnedResult.Value<NativeEmployeeEnrollmentRecordV1>>(
                stage { preparedEnrollment(it, seam.environment.bootCount) },
            ).value
            val retainedState = NativeEmployeeEnrollmentStateV1(0L, listOf(record))
            assertEquals(
                retainedState,
                assertIs<AndroidOwnedResult.Value<NativeEmployeeEnrollmentStateV1>>(
                    stage { it.retainEmployeeEnrollments(retainedState) },
                ).value,
            )

            // Warm cache read should already be populated from retainEmployeeEnrollments -> readEmployeeEnrollments.
            val decryptsAfterRetain = enrollmentLedgerDecrypts.get()
            assertEquals(
                retainedState,
                assertIs<AndroidOwnedResult.Value<NativeEmployeeEnrollmentStateV1?>>(
                    stage { it.readEmployeeEnrollments() },
                ).value,
            )
            assertEquals(decryptsAfterRetain, enrollmentLedgerDecrypts.get(), "Warm read should not re-decrypt ledger")

            val revisionBefore = assertIs<AndroidOwnedResult.Value<SelfOwnedCompanyStateView?>>(
                stage { it.companyState() },
            ).value!!.original.revision
            val actionBytes = NativeEmployeeEnrollmentWireV1.actionMessage(record)
            val actionDigest = try { sha256(actionBytes) } finally { actionBytes.fill(0) }

            // Failed head auth updates head throttle + bumps original.revision.
            val refused = assertIs<AndroidOwnedResult.Unavailable>(
                stage {
                    it.authenticateEmployeeEnrollment(
                        record.originalActionId,
                        actionDigest,
                        "head.perf",
                        "wrong-synthetic-pass".toCharArray(),
                        record.preparedHead.deadlineElapsedMillis,
                    )
                },
            )
            assertEquals(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED, refused.reason)
            val afterWrong = assertIs<AndroidOwnedResult.Value<SelfOwnedCompanyStateView?>>(
                stage { it.companyState() },
            ).value!!
            assertTrue(afterWrong.original.revision > revisionBefore)
            assertTrue(afterWrong.head.failedAttempts > 0)

            // VerifiedLedgerIdentity MUST stay warm across the head throttle/revision update.
            assertEquals(
                retainedState,
                assertIs<AndroidOwnedResult.Value<NativeEmployeeEnrollmentStateV1?>>(
                    stage { it.readEmployeeEnrollments() },
                ).value,
            )
            assertEquals(
                decryptsAfterRetain,
                enrollmentLedgerDecrypts.get(),
                "Head throttle failure must not invalidate VerifiedLedgerIdentity cache",
            )

            // Successful head auth updates company container twice more (reserve + clear throttle).
            seam.elapsed.addAndGet(afterWrong.head.cooldownMillis)
            assertIs<AndroidOwnedResult.Value<SelfOwnedCompanyHeadApproval>>(
                stage {
                    it.authenticateEmployeeEnrollment(
                        record.originalActionId,
                        actionDigest,
                        "head.perf",
                        headSecret.toCharArray(),
                        record.preparedHead.deadlineElapsedMillis,
                    )
                },
            )
            assertEquals(
                retainedState,
                assertIs<AndroidOwnedResult.Value<NativeEmployeeEnrollmentStateV1?>>(
                    stage { it.readEmployeeEnrollments() },
                ).value,
            )
            assertEquals(
                decryptsAfterRetain,
                enrollmentLedgerDecrypts.get(),
                "Successful head auth throttle transitions must not invalidate VerifiedLedgerIdentity cache",
            )

            // Tampering with on-disk ledger bytes must still miss cache and fail closed with STATE_UNCERTAIN.
            val tampered = checkNotNull(seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.EMPLOYEE_ENROLLMENTS]).copyOf()
            tampered[tampered.size / 2] = (tampered[tampered.size / 2].toInt() xor 1).toByte()
            seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.EMPLOYEE_ENROLLMENTS] = tampered
            val failed = assertIs<AndroidOwnedResult.Unavailable>(
                stage { it.readEmployeeEnrollments() },
            )
            assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, failed.reason)
        } finally {
            seam.closeWork(work)
        }
    }

    private fun preparedEnrollment(
        custody: SelfOwnedDesktopCompanyCustodyV2,
        bootCount: Int,
    ): NativeEmployeeEnrollmentRecordV1 {
        val original = checkNotNull(custody.companyOriginal())
        val state = checkNotNull(custody.companyState())
        val scope = BranchScope(original.original.organizationId, original.original.companyId, id())
        val device = id()
        val firstActor = id()
        val actor = id()
        val coordinates = SelfOwnedAllocationCoordinatesV1(
            id(), scope, id(), id(), device, id(), id(), id(), id(), firstActor,
        )
        val policy = ActivatedLocalPolicy(scope, actor, Revision(0), emptyList(), LocalSessionPolicy(), ThrottlePolicy())
        val login = LocalLoginIdentifier("employee.perf")
        val tokens = LocalTokenPolicy(60_000L, 120_000L)
        val definition = LocalEmployeeEnrollmentDefinition.capture(
            requestId = id(),
            definition = LocalAccountProvisioning(actor, login, policy, tokens, setOf(device)),
            credentialWasProvided = true,
            canonicalPolicy = LocalBranchInstallationWireV2.encodePolicy(policy),
            canonicalConfiguration = LocalBranchInstallationWireV2.encodeConfiguration(
                LocalAuthConfiguration(scope, actor, Revision(0), login, tokens),
            ),
            retainedAdmissions = listOf(
                LocalDeviceAdmission(scope, device, Revision(0), true, "synthetic-device", null, emptySet()),
            ),
        )
        val root = state.original.root.copyWireBytes()
        val rootDigest = try { sha256(root) } finally { root.fill(0) }
        val parent = NativeHistoryRecordedHeadV2(1L, digest('1'), digest('2'), 0L, 1L, digest('3'), digest('4'), digest('5'))
        val target = NativeEmployeeEnrollmentTargetV1(
            coordinates, digest('6'), digest('7'), id(), digest('8'), digest('9'), Revision(0),
            parent, digest('a'), original.original.rootId,
            original.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId, rootDigest,
            original.original.actionId, original.headAuthorityId, original.headEnrollmentId,
            custody.rootFingerprint(),
        )
        val observation = LocalAuthenticationObservation(id(), MonotonicMoment(id(), 1L))
        val head = NativeEmployeeEnrollmentHeadV1(
            facts.companyName, state.head.name, state.head.login, state.head.accountRevision,
            state.head.credentialRevision, state.original.revision, bootCount, observation, Long.MAX_VALUE / 4,
        )
        return NativeEmployeeEnrollmentRecordV1(
            id(), id(), id(), id(), target, SelfOwnedOctetsV1(definition.copyWireBytes()), head,
            LocalEmployeeEnrollmentPhase.PREPARED,
        )
    }
}
