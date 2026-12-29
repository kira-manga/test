package com.ukkera.pos.security

import com.ukkera.pos.security.desktopseamv2.DesktopSeamV2Double
import com.ukkera.pos.security.independent.sdkassociationv1.FrozenNativeSdkAssociationV1
import com.ukkera.pos.security.independent.sdkassociationv1.text
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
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

    @Test
    fun retainDevicePairingsAndAdmissionsSucceedWithWarmCacheAcrossFreshBootstrapDecodes() {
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
        val pairingsAad = SelfOwnedNativeCompanyLedgerWireV2.aad(
            SelfOwnedCompanyLedgerKindV2.DEVICE_PAIRINGS,
            bootstrap,
        )
        val admissionsAad = SelfOwnedNativeCompanyLedgerWireV2.aad(
            SelfOwnedCompanyLedgerKindV2.DEVICE_ADMISSIONS,
            bootstrap,
        )
        val pairingsDecrypts = AtomicInteger(0)
        val admissionsDecrypts = AtomicInteger(0)
        val countingKeys = object : SelfOwnedCompanyNativeKeysV2 by seam.keys {
            override fun openRegistryV2(aad: ByteArray, envelope: SelfOwnedRegistryEnvelopeV2): ByteArray {
                if (aad.contentEquals(pairingsAad)) pairingsDecrypts.incrementAndGet()
                if (aad.contentEquals(admissionsAad)) admissionsDecrypts.incrementAndGet()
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

            val original = assertIs<AndroidOwnedResult.Value<SelfOwnedCompanyBootstrapView?>>(
                stage { it.companyOriginal() },
            ).value!!
            val state = assertIs<AndroidOwnedResult.Value<SelfOwnedCompanyStateView?>>(
                stage { it.companyState() },
            ).value!!
            val rootFingerprint = assertIs<AndroidOwnedResult.Value<String>>(
                stage { it.rootFingerprint() },
            ).value

            val scope = BranchScope(original.original.organizationId, original.original.companyId, id())
            val masterDevice = id()
            val targetDevice = id()
            val targetKeyId = id()
            val targetKeyPair = KeyPairGenerator.getInstance("EC")
                .apply { initialize(ECGenParameterSpec("secp256r1")) }
                .generateKeyPair()
            val targetPoint = JvmP256Primitives.point(targetKeyPair.public as ECPublicKey)
            val admission = LocalDeviceAdmission(
                scope = scope,
                deviceId = targetDevice,
                revision = Revision(0),
                admitted = true,
                publicKeyIdentifier = targetKeyId.value,
                publicFingerprint = sha256(targetPoint).value,
                capabilities = emptySet(),
            )
            val targetDescriptor = LocalDevicePairingTargetDescriptor.capture(admission, targetKeyId, targetPoint)
            val sdkOrig = FrozenNativeSdkAssociationV1.original
            val sdkIdentity = LocalDevicePairingSdkIdentityV2.captureDesktop(
                originalAcquisitionId = id(),
                originalPreparationId = id(),
                target = targetDescriptor,
                installedApplication = SelfOwnedWindowsPackagedAppIdentityV2(
                    "Ukkera.POS.Test_n9kkbga0qmnm6",
                    "Ukkera.POS.Test_n9kkbga0qmnm6!UkkeraPOS",
                ),
                appId = AppId(sdkOrig.text("sdk_app_id")),
                peerId = PeerId(sdkOrig.text("sdk_peer_id")),
                fingerprint = PeerFingerprint(sdkOrig.text("sdk_fingerprint")),
                pairingQr = sdkOrig.text("sdk_pairing_qr"),
            )
            val canonicalServiceAdmission = LocalDeviceAdmissionPlaintextCodecV1.encode(admission)
            val definition = LocalDevicePairingDefinition.captureSdkBound(
                requestId = id(),
                target = targetDescriptor,
                canonicalServiceAdmission = canonicalServiceAdmission,
                retainedAdmissions = listOf(
                    LocalDeviceAdmission(scope, masterDevice, Revision(0), true, "synthetic-master", null, emptySet()),
                ),
                sdkIdentity = sdkIdentity,
            )
            val coordinates = SelfOwnedAllocationCoordinatesV1(
                id(), scope, id(), id(), masterDevice, id(), id(), id(), id(), id(),
            )
            val rootBytes = state.original.root.copyWireBytes()
            val rootDigest = try { sha256(rootBytes) } finally { rootBytes.fill(0) }
            val parent = NativeHistoryRecordedHeadV2(1L, digest('1'), digest('2'), 0L, 1L, digest('3'), digest('4'), digest('5'))
            val origin = NativeDevicePairingOriginV1(
                coordinates = coordinates,
                allocationDigest = digest('6'),
                bindingDigest = digest('7'),
                installationRequestId = id(),
                installationDefinitionDigest = digest('8'),
                installationReceiptDigest = digest('9'),
                authorityEpoch = Revision(0),
                preparationParent = parent,
                preparationAnchorDigest = digest('a'),
                rootId = original.original.rootId,
                rootKeyId = original.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId,
                rootDocumentDigest = rootDigest,
                foundingActionId = original.original.actionId,
                headAuthorityId = original.headAuthorityId,
                headEnrollmentId = original.headEnrollmentId,
                rootFingerprint = rootFingerprint,
            )
            val bootId = id()
            val issuerContextId = id()
            val observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, 1L))
            val preparedHead = NativeDevicePairingHeadV1(
                facts.companyName,
                state.head.name,
                state.head.login,
                state.head.accountRevision,
                state.head.credentialRevision,
                state.original.revision,
                seam.environment.bootCount,
                observation,
                Long.MAX_VALUE / 4,
            )
            val body = NativeDevicePairingBodyV1(
                originalActionId = id(),
                origin = origin,
                definition = SelfOwnedOctetsV1(definition.copyWireBytes()),
                preparedHead = preparedHead,
                nonce = SelfOwnedOctetsV1(ByteArray(32) { (it + 1).toByte() }),
            )
            val preparedRecord = NativeDevicePairingRecordV1(body, LocalDevicePairingPhase.PREPARED)
            val preparedState = NativeDevicePairingStateV1(0L, listOf(preparedRecord))

            // 1. First retainDevicePairings must succeed across fresh bootstrap decode (regression for P0-1).
            assertEquals(
                preparedState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1>>(
                    stage { it.retainDevicePairings(preparedState) },
                ).value,
            )
            val pairingDecryptsAfterFirst = pairingsDecrypts.get()
            assertEquals(
                preparedState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1?>>(
                    stage { it.readDevicePairings() },
                ).value,
            )
            assertEquals(pairingDecryptsAfterFirst, pairingsDecrypts.get(), "Warm readDevicePairings must not re-decrypt")

            // 2. Step through the full pairing state machine (TARGET_PROVED -> HEAD_CONSENT_INTENT -> SIGNING_INTENT -> APPROVED).
            val challenge = LocalDevicePairingChallenge.fromNative(body)
            val possessionMsg = NativeDevicePairingWireV1.possessionMessage(challenge)
            val possessionSig = JvmP256Primitives.sign(targetKeyPair.private, possessionMsg)
            val possession = LocalDevicePairingPossession.capture(challenge, possessionSig)
            val provedRecord = preparedRecord.copy(
                phase = LocalDevicePairingPhase.TARGET_PROVED,
                possession = SelfOwnedOctetsV1(possession.copyWireBytes()),
            )
            val provedState = NativeDevicePairingStateV1(1L, listOf(provedRecord))
            assertEquals(
                provedState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1>>(
                    stage { it.retainDevicePairings(provedState) },
                ).value,
            )

            val actionDigest = sha256(NativeDevicePairingWireV1.actionMessage(provedRecord))
            val consent = NativeDevicePairingConsentV1(
                consentId = id(),
                actionDigest = actionDigest,
                observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, 2L)),
                accountRevision = state.head.accountRevision,
                credentialRevision = state.head.credentialRevision,
                retainedRevision = state.original.revision,
                osBootCount = seam.environment.bootCount,
                deadlineElapsedMillis = Long.MAX_VALUE / 4,
            )
            val consentRecord = provedRecord.copy(
                phase = LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
                consent = consent,
            )
            val consentState = NativeDevicePairingStateV1(2L, listOf(consentRecord))
            assertEquals(
                consentState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1>>(
                    stage { it.retainDevicePairings(consentState) },
                ).value,
            )

            val approvedHead = NativeDevicePairingApprovedHeadV1(
                accountRevision = consent.accountRevision,
                credentialRevision = consent.credentialRevision,
                retainedRevision = consent.retainedRevision,
                osBootCount = consent.osBootCount,
                deadlineElapsedMillis = consent.deadlineElapsedMillis,
            )
            val signingIntent = consentRecord.copy(
                phase = LocalDevicePairingPhase.SIGNING_INTENT,
                approvedHead = approvedHead,
            )
            val signingState = NativeDevicePairingStateV1(3L, listOf(signingIntent))
            assertEquals(
                signingState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1>>(
                    stage { it.retainDevicePairings(signingState) },
                ).value,
            )

            val endorsementSig = seam.keys.signRootEndorsement(NativeDevicePairingWireV1.endorsementMessage(signingIntent))
            val approvedRecord = signingIntent.copy(
                phase = LocalDevicePairingPhase.APPROVED,
                rootEndorsement = SelfOwnedOctetsV1(endorsementSig),
            )
            val approvedState = NativeDevicePairingStateV1(4L, listOf(approvedRecord))

            assertEquals(
                approvedState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1>>(
                    stage { it.retainDevicePairings(approvedState) },
                ).value,
            )
            val pairingDecryptsAfterSecond = pairingsDecrypts.get()
            assertEquals(
                approvedState,
                assertIs<AndroidOwnedResult.Value<NativeDevicePairingStateV1?>>(
                    stage { it.readDevicePairings() },
                ).value,
            )
            assertEquals(pairingDecryptsAfterSecond, pairingsDecrypts.get(), "Warm readDevicePairings after APPROVED must not re-decrypt")

            // 3. retainDeviceAdmissions must also succeed across fresh bootstrap decode and stay warm (regression for P0-1).
            val admissionRecord = NativeDeviceAdmissionRecordV1(
                pairing = approvedRecord,
                dispatchId = id(),
                dispatchObservation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, 3L)),
                phase = NativeDeviceAdmissionPhaseV1.DISPATCH_INTENT,
            )
            val admissionState = NativeDeviceAdmissionStateV1(0L, listOf(admissionRecord))
            assertEquals(
                admissionState,
                assertIs<AndroidOwnedResult.Value<NativeDeviceAdmissionStateV1>>(
                    stage { it.retainDeviceAdmissions(admissionState) },
                ).value,
            )
            val admissionDecryptsAfterRetain = admissionsDecrypts.get()
            assertEquals(
                admissionState,
                assertIs<AndroidOwnedResult.Value<NativeDeviceAdmissionStateV1?>>(
                    stage { it.readDeviceAdmissions() },
                ).value,
            )
            assertEquals(admissionDecryptsAfterRetain, admissionsDecrypts.get(), "Warm readDeviceAdmissions must not re-decrypt")

            // 4. Tampering with on-disk DEVICE_ADMISSIONS bytes fails closed with STATE_UNCERTAIN.
            val validAdmissions = checkNotNull(seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.DEVICE_ADMISSIONS]).copyOf()
            val tamperedAdmissions = validAdmissions.copyOf()
            tamperedAdmissions[tamperedAdmissions.size / 2] = (tamperedAdmissions[tamperedAdmissions.size / 2].toInt() xor 1).toByte()
            seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.DEVICE_ADMISSIONS] = tamperedAdmissions
            assertEquals(
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                assertIs<AndroidOwnedResult.Unavailable>(stage { it.readDeviceAdmissions() }).reason,
            )
            seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.DEVICE_ADMISSIONS] = validAdmissions
        } finally {
            seam.closeWork(work)
        }

        // 5. On a fresh owned-work handle, tampering with on-disk DEVICE_PAIRINGS bytes also fails closed with STATE_UNCERTAIN.
        val work2 = seam.openWork()
        try {
            val custody2 = SelfOwnedDesktopCompanyCustodyV2(
                seam.environment,
                seam.store,
                countingKeys,
                work2,
                AndroidLocalCompanyIssuanceGate(),
            )
            val tamperedPairings = checkNotNull(seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.DEVICE_PAIRINGS]).copyOf()
            tamperedPairings[tamperedPairings.size / 2] = (tamperedPairings[tamperedPairings.size / 2].toInt() xor 1).toByte()
            seam.ledgerBytes[SelfOwnedCompanyLedgerKindV2.DEVICE_PAIRINGS] = tamperedPairings
            val failed = runBlocking {
                work2.run {
                    object : AndroidOwnedTask<NativeDevicePairingStateV1?> {
                        override fun execute(): NativeDevicePairingStateV1? = custody2.readDevicePairings()
                        override fun discard(value: NativeDevicePairingStateV1?) = Unit
                        override fun clearInputs() = Unit
                    }
                }
            }
            assertEquals(
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                assertIs<AndroidOwnedResult.Unavailable>(failed).reason,
            )
        } finally {
            seam.closeWork(work2)
        }
    }
}
