package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.catalog.store.LocalActivateSerialRegistrationV1
import com.ukkera.pos.catalog.store.LocalBeginPurchasingDocumentV1
import com.ukkera.pos.catalog.store.LocalCompletePurchasingDocumentV1
import com.ukkera.pos.catalog.store.LocalPurchasingDocumentProfileV1
import com.ukkera.pos.catalog.store.LocalSerialRegistrationCodecV1
import com.ukkera.pos.catalog.store.UnavailableCompanyPublicationSignatureVerifier
import com.ukkera.pos.database.IosMasterOriginalKeyCustody
import com.ukkera.pos.database.IosSelfOwnedMasterRoom
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.UnqualifiedMasterRuntime
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.IosKeychainSdkIdentityStore
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSelfOwnedSigningKey
import com.ukkera.pos.security.IosSelfOwnedSigningKeyBinding
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.IosSimulatorFixtureNamespace
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalPublishedSerialRegistrationV1
import com.ukkera.pos.security.LocalSerialAuthorityReferenceV1
import com.ukkera.pos.security.LocalSerialRegistrationReferenceV1
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalSignedSerialRegistrationV1
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.security.PurchasingEvidencePurposeV1
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosBootSessionV1
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.SelfOwnedIosNativeProfileV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.NSTemporaryDirectory
import platform.posix.usleep
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Real iOS Simulator native composition tests covering:
 * - #251 (`IosEncryptedClientCredentialJournal` + `IosEncryptedClientIntentJournal` encrypted custody & cold reopen)
 * - #252 (`IosLocalMasterBranchRuntime` genuine Room v10 + Keychain + journal composition)
 * - #253 (`IosLocalClientBranchRuntime` Client-only LAN composition with zero Master Room custody)
 * - #438 (journal limits > 256 KiB aligned across plaintext, AES-GCM envelope +28, and filesystem + over-limit refusal)
 * - #439 (per-owner isolated journal storage for multiple actors on the same device/branch/slot + legacy root compat)
 * - #462 (simulator fixtures strictly separated from production identity admission and composition)
 * - #465 (concurrent Room and journal continuity observations stay healthy and retire on changed boot)
 */
@OptIn(ExperimentalForeignApi::class)
class IosMasterClientCompositionNativeSupportingTest {
    private fun syntheticAppIdentity(): SelfOwnedIosActiveAppIdentityV2 =
        SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.ukkera.pos.local",
            appIdGroup = "TEAM123456.com.ukkera.pos.local",
        )

    private fun freshContainerBase(): String {
        val path = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-gateway-${DomainId.random().value}"
        NSFileManager.defaultManager.createDirectoryAtPath(
            path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        return path
    }

    private fun trainingSlot1(): SelfOwnedIosCompositionNamespaceV1 =
        SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, LocalTrainingCompositionSlot.TRAINING_1)

    private fun IosSimulatorFixtureNamespace.asJournalAccess(): IosJournalNamespaceAccess =
        object : IosJournalNamespaceAccess {
            override fun assertContinuity() = this@asJournalAccess.assertContinuity()
            override fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
                this@asJournalAccess.readJournalFile(journalScope, name, maximumBytes)
            override fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
                this@asJournalAccess.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
            override fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
                this@asJournalAccess.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
            override fun listJournalFileNames(journalScope: String, prefix: String): List<String> =
                this@asJournalAccess.listJournalFileNames(journalScope, prefix)
            override fun deleteJournalFileIfPresent(journalScope: String, name: String) =
                this@asJournalAccess.deleteJournalFileIfPresent(journalScope, name)
            override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
                this@asJournalAccess.readLegacyRootJournalFile(name, maximumBytes)
            override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
                this@asJournalAccess.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
            override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
                this@asJournalAccess.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
            override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
                this@asJournalAccess.listLegacyRootJournalFileNames(prefix)
            override fun deleteLegacyRootJournalFileIfPresent(name: String) =
                this@asJournalAccess.deleteLegacyRootJournalFileIfPresent(name)
        }

    private fun syntheticTokenBytes(prefix: String, sessionId: DomainId, fillSeed: Byte): ByteArray {
        val out = ByteArray(52) { fillSeed }
        prefix.indices.forEach { out[it] = prefix[it].code.toByte() }
        val locator = sessionId.value.replace("-", "")
        for (index in 0 until 16) {
            out[4 + index] = ((locator[index * 2].digitToInt(16) shl 4) or locator[index * 2 + 1].digitToInt(16)).toByte()
        }
        return out
    }

    private fun syntheticStagedIntent(
        owner: LocalClientIdentity,
        operationId: OperationId,
        codeSuffix: String,
    ): StoredClientIntentV1 {
        val inertDigest = PayloadDigest("01".repeat(32))
        val registrationId = DomainId.random()
        val publicationId = DomainId.random()
        val serialId = DomainId.random()
        val skuId = DomainId.random()
        val skuPublicationId = DomainId.random()
        val from = UtcInstant.parseCanonical("2031-04-05T12:00:00Z")
        val until = UtcInstant.parseCanonical("2031-04-05T13:00:00Z")
        val code = "IOS-$codeSuffix"
        val signed = LocalSignedSerialRegistrationV1(
            definition = LocalPublishedSerialRegistrationV1(
                scope = owner.scope,
                allocationId = DomainId.random(),
                allocationDigest = inertDigest,
                serialAuthority = LocalSerialAuthorityReferenceV1(
                    authorityId = DomainId.random(),
                    publicationId = DomainId.random(),
                    contentDigest = inertDigest,
                    issuerOriginDigest = inertDigest,
                ),
                publicationId = publicationId,
                registrationId = registrationId,
                revision = Revision(1L),
                previous = null,
                serialId = serialId,
                serialCode = code,
                skuId = skuId,
                skuPublicationId = skuPublicationId,
                skuPublicationDigest = inertDigest,
                validFrom = from,
                validUntil = until,
            ),
            signingKeyId = DomainId.random(),
            signatureHex = "0".repeat(128),
        )
        val request = LocalSerialRegistrationCodecV1.activate(
            operationId,
            LocalActivateSerialRegistrationV1(signed, null),
        )
        val intent = LocalCommandIntent(
            operationId = operationId,
            action = LocalAction.SERIAL_REGISTRATION_ACTIVATE,
            formVersion = 1,
            reference = LocalRecordReference(LocalRecordKind.SERIAL_REGISTRATION_PUBLICATION, publicationId),
            values = listOf(
                LocalScalarInput(LocalField.DOCUMENT_ID, LocalScalarValue.Identifier(registrationId)),
                LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(publicationId)),
                LocalScalarInput(LocalField.CONFIRMED, LocalScalarValue.Flag(true)),
            ),
        )
        return StoredClientIntentV1.staged(
            owner = owner,
            intent = intent,
            request = request,
            label = LocalText("Serial activation $codeSuffix", "تفعيل الرقم التسلسلي $codeSuffix"),
            summary = listOf(
                LocalRecordValue(
                    LocalText("Serial", "الرقم التسلسلي"),
                    LocalText("${serialId.value} / $code", "${serialId.value} / $code"),
                ),
            ),
        )
    }

    private fun syntheticRecordedResult(
        owner: LocalClientIdentity,
        operationId: OperationId,
        sequence: Long,
    ): StoredKernelResultV1 = StoredKernelResultV1(
        operationId = operationId,
        originalActorId = owner.actorId,
        committed = true,
        code = "serial.registration.activated",
        payloadHex = "7b7d",
        authorityEpoch = Revision(1L),
        sequence = JournalSequence(sequence),
        recordedAt = UtcInstant.parseCanonical("2031-04-05T12:05:00Z"),
    )

    private fun syntheticLargeDocumentarySource(
        owner: LocalClientIdentity,
        originalBytes: ByteArray,
    ): StoredClientDocumentarySourceV1 {
        val documentId = DomainId.random()
        val beginOp = OperationId.random()
        val chunkCount = (originalBytes.size - 1) / LocalPurchasingDocumentProfileV1.CHUNK_BYTES + 1
        val chunkDigests = List(chunkCount) { index ->
            val start = index * LocalPurchasingDocumentProfileV1.CHUNK_BYTES
            val end = minOf(originalBytes.size, start + LocalPurchasingDocumentProfileV1.CHUNK_BYTES)
            sha256(originalBytes.copyOfRange(start, end))
        }
        val chunkOps = List(chunkCount) { OperationId.random() }
        val completeOp = OperationId.random()
        val begin = LocalBeginPurchasingDocumentV1(
            documentId = documentId,
            supplierId = DomainId.random(),
            expectedSupplierRevision = Revision(1L),
            supplierReferenceOriginal = "SUP-IOS-LARGE-001",
            documentDate = null,
            purpose = PurchasingEvidencePurposeV1.SUPPLIER_INVOICE,
            media = PurchasingEvidenceMediaV1.PDF,
            originalFileName = "synthetic-invoice-200k.pdf",
            byteLength = originalBytes.size,
            exactBytesDigest = sha256(originalBytes),
            chunkDigests = chunkDigests,
        )
        val complete = LocalCompletePurchasingDocumentV1(
            documentId = documentId,
            beginOperationId = beginOp,
        )
        return StoredClientDocumentarySourceV1.prepare(
            owner = owner,
            beginOperationId = beginOp,
            begin = begin,
            chunkOperationIds = chunkOps,
            completeOperationId = completeOp,
            complete = complete,
            originalBytes = originalBytes,
        )
    }

    private fun syntheticLargeEnrollment(
        scope: BranchScope,
        deviceId: DomainId,
        grantCount: Int,
        loginLabel: String,
    ): StoredClientEnrollmentV1 {
        val actorId = DomainId.random()
        val grants = List(grantCount) { idx ->
            PermissionGrant(
                permission = Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
                scope = scope,
                effect = GrantEffect.ALLOW,
                targetIds = setOf(DomainId("77000000-0000-4000-8000-${(idx + 1).toString().padStart(12, '0')}")),
            )
        }
        val provisioning = LocalAccountProvisioning(
            actorId = actorId,
            login = LocalLoginIdentifier(loginLabel),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = actorId,
                revision = Revision(0L),
                grants = grants,
                sessionPolicy = LocalSessionPolicy(maximumConcurrentSessions = 2),
                throttlePolicy = ThrottlePolicy(),
            ),
            tokenPolicy = LocalTokenPolicy(accessLifetimeMillis = 60_000L, workLifetimeMillis = 600_000L),
            admittedDeviceIds = setOf(deviceId),
        )
        return StoredClientEnrollmentV1.capture(DomainId.random(), provisioning)
            .copy(outcome = StoredEnrollmentOutcomeV1.APPLIED, eventId = DomainId.random())
    }

    @Test
    fun iosEncryptedClientJournalsCreatePersistAndColdReopen() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val credOwner = LocalClientDeviceIdentity(scope, deviceId)
        val intentOwner = LocalClientIdentity(scope, actorId, deviceId)
        val credJournalId = DomainId.random()
        val intentJournalId = DomainId.random()
        val keyId = DomainId.random()
        val purpose = "client-journal-${keyId.value.take(12)}"

        val ns1 = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val key1 = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val access1 = ns1.asJournalAccess()
            // openExisting MUST fail closed before creation.
            assertFailsWith<IllegalStateException> {
                IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(credOwner, access1, key1, credJournalId)
            }
            assertFailsWith<IllegalStateException> {
                IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(intentOwner, access1, key1, intentJournalId)
            }

            val cred1 = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwner, access1, key1, credJournalId)
            val intent1 = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(intentOwner, access1, key1, intentJournalId)
            try {
                // Duplicate createNew MUST fail closed.
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwner, access1, key1, credJournalId)
                }
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(intentOwner, access1, key1, intentJournalId)
                }
                val initialPending = intent1.pending()
                assertTrue(initialPending is JournalRead.Value && initialPending.value.isEmpty())
            } finally {
                intent1.close()
                cred1.close()
            }
        } finally {
            key1.close()
            ns1.close()
        }

        // Cold reopen across closed namespace and Keychain handle.
        val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
        val key2 = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            val access2 = ns2.asJournalAccess()
            val cred2 = IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(credOwner, access2, key2, credJournalId)
            val intent2 = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(intentOwner, access2, key2, intentJournalId)
            try {
                val reopenedPending = intent2.pending()
                assertTrue(reopenedPending is JournalRead.Value && reopenedPending.value.isEmpty())
            } finally {
                intent2.close()
                cred2.close()
            }
        } finally {
            key2.close()
            ns2.close()
        }
    }

    @Test
    fun iosLocalClientBranchRuntimeComposesWithoutMasterRoom() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val keyId = DomainId.random()
        val purpose = "client-rt-${keyId.value.take(12)}"

        val ns = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val access = ns.asJournalAccess()
            val sdkIdentity = IosKeychainSdkIdentityStore(slot, DomainId.random(), appIdGroup = null)
            val credJournal = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actorId, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val runtime = IosLocalClientBranchRuntime.composeForSimulatorFixture(
                scope = scope,
                deviceId = deviceId,
                assertNamespaceContinuity = ns::assertContinuity,
                closeClientNamespace = ns::close,
                sdkIdentity = sdkIdentity,
                credentialJournal = credJournal,
                compositionMode = LocalSetupCompositionMode.TRAINING,
            )
            try {
                // Simulator-fixture Client runtime MUST fail closed if asked for a production namespace (#462).
                assertFailsWith<IllegalStateException> { runtime.clientNamespace }
                runtime.attachActorIntentJournal(intentJournal)
                val deps = runtime.appDependencies()
                assertEquals(PlatformFamily.IOS, deps.platform.family)
                assertFalse(deps.platform.liveBranchHostingQualified)
                assertFalse(deps.centralServicesEnabled)
                assertEquals(LocalSetupCompositionMode.TRAINING, deps.compositionMode)
            } finally {
                runtime.close()
            }
        } finally {
            storageKey.close()
        }
    }

    @Test
    fun iosLocalMasterBranchRuntimeComposesRoomV10AndJournalsAndRefusesProductionBoundaryMixing() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val storageKeyId = DomainId.random()
        val pepperKeyId = DomainId.random()

        // Production namespace acquisition MUST fail closed on simulator / missing native observation (#462).
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.createNew(expected, slot)
        }

        val ns = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, "master-s-${storageKeyId.value.take(10)}", storageKeyId, appIdGroup = null)
        val pepperKey = IosSelfOwnedStorageKey.createNew(slot, "master-p-${pepperKeyId.value.take(10)}", pepperKeyId, appIdGroup = null)
        val dbPath: String
        try {
            val access = ns.asJournalAccess()
            val room = IosSelfOwnedMasterRoom.createNewForSimulatorFixture(
                databaseDirectoryPath = ns::databaseDirectoryPath,
                verifyContinuity = ns::assertContinuity,
            )
            dbPath = room.databasePath
            val sdkIdentity = IosKeychainSdkIdentityStore(slot, DomainId.random(), appIdGroup = null)
            val credJournal = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actorId, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val boot = IosOriginalBootSession.observe()
            val bootId = DomainId.random()
            val issuerContextId = DomainId.random()
            val peer = LocalAuthenticatedPeer(
                connectionId = DomainId.random(),
                scope = scope,
                deviceId = deviceId,
                publicKeyIdentifier = "ios-sim-master-${deviceId.value.take(8)}",
                publicFingerprint = null,
                currentLifetime = { true },
            )

            // Production compose() MUST refuse simulator-fixture Room and credential journal (#462).
            assertFailsWith<IllegalStateException> {
                IosLocalMasterBranchRuntime.compose(
                    scope = scope,
                    authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1L)),
                    serviceIncarnationId = DomainId.random(),
                    masterRoom = room,
                    storageKey = storageKey,
                    storageKeyReference = ProtectedStorageKeyReference(storageKeyId),
                    pepperKey = pepperKey,
                    pepperReference = ProtectedPepperReference(pepperKeyId),
                    sdkIdentity = sdkIdentity,
                    credentialJournal = credJournal,
                    signatures = UnavailableCompanyPublicationSignatureVerifier,
                    labels = LocalBranchDisplayLabels(scope, "Synthetic iOS Company", "Synthetic iOS Branch"),
                    localPeer = peer,
                    peers = { id -> if (id == peer.connectionId) peer else null },
                    environment = { LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, boot.elapsedMillis())) },
                    runtimeVerifier = UnqualifiedMasterRuntime,
                    clock = { UtcInstant(Instant.fromEpochMilliseconds(1_760_000_000_000L)) },
                    retirement = { _ -> },
                    compositionMode = LocalSetupCompositionMode.TRAINING,
                )
            }

            // Production composeMasterEndpoint() MUST also refuse a simulator-fixture Room (#462).
            assertFailsWith<IllegalStateException> {
                room.composeMasterEndpoint(
                    scope = scope,
                    authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1L)),
                    storageKey = storageKey,
                    storageKeyReference = ProtectedStorageKeyReference(storageKeyId),
                    pepperKey = pepperKey,
                    pepperReference = ProtectedPepperReference(pepperKeyId),
                    handlers = emptyList(),
                    readHandlers = emptyList(),
                    environment = { LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, boot.elapsedMillis())) },
                    peers = { id -> if (id == peer.connectionId) peer else null },
                    runtime = UnqualifiedMasterRuntime,
                    clock = { UtcInstant(Instant.fromEpochMilliseconds(1_760_000_000_000L)) },
                    retirement = { _ -> },
                )
            }

            val authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1L))
            val runtime = IosLocalMasterBranchRuntime.composeForSimulatorFixture(
                scope = scope,
                serviceIncarnationId = DomainId.random(),
                masterRoom = room,
                sdkIdentity = sdkIdentity,
                credentialJournal = credJournal,
                signatures = UnavailableCompanyPublicationSignatureVerifier,
                labels = LocalBranchDisplayLabels(scope, "Synthetic iOS Company", "Synthetic iOS Branch"),
                localPeer = peer,
                compositionMode = LocalSetupCompositionMode.TRAINING,
                endpointFactory = { handlers, readHandlers, stockProjection ->
                    room.composeMasterEndpointForSimulatorFixture(
                        scope = scope,
                        authority = authority,
                        storageKey = storageKey,
                        storageKeyReference = ProtectedStorageKeyReference(storageKeyId),
                        pepperKey = pepperKey,
                        pepperReference = ProtectedPepperReference(pepperKeyId),
                        handlers = handlers,
                        readHandlers = readHandlers,
                        environment = { LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, boot.elapsedMillis())) },
                        peers = { id -> if (id == peer.connectionId) peer else null },
                        runtime = UnqualifiedMasterRuntime,
                        clock = { UtcInstant(Instant.fromEpochMilliseconds(1_760_000_000_000L)) },
                        retirement = { _ -> },
                        stockProjection = stockProjection,
                    )
                },
            )
            try {
                runtime.attachActorIntentJournal(intentJournal)
                val deps = runtime.appDependencies(liveBranchHostingQualified = false)
                assertEquals(PlatformFamily.IOS, deps.platform.family)
                assertFalse(deps.centralServicesEnabled)
                assertEquals(LocalSetupCompositionMode.TRAINING, deps.compositionMode)
            } finally {
                runtime.close()
            }
        } finally {
            pepperKey.close()
            storageKey.close()
            ns.close()
        }

        // Verify the owned Room v10 database survives cold reopen after Master runtime close.
        val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
        try {
            val room2 = IosSelfOwnedMasterRoom.openExistingForSimulatorFixture(
                databaseDirectoryPath = ns2::databaseDirectoryPath,
                verifyContinuity = ns2::assertContinuity,
            )
            try {
                assertFalse(room2.createdThisLifetime)
                assertEquals(dbPath, room2.databasePath)
            } finally {
                room2.close()
            }
        } finally {
            ns2.close()
        }
    }

    @Test
    fun iosConcurrentRoomAndJournalContinuityChecksStayHealthyAndRetireOnChangedBoot() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val keyId = DomainId.random()
        val purpose = "concurrent-${keyId.value.take(12)}"

        val bootLock = NSLock()
        var currentBoot = SelfOwnedIosBootSessionV1("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")
        var tickNanos = 1_000_000_000uL

        val ns = IosSimulatorFixtureNamespace.createNew(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
            bootObserver = {
                IosOriginalBootSession.observeWith(
                    bootIdReader = {
                        bootLock.lock()
                        try { currentBoot } finally { bootLock.unlock() }
                    },
                    monotonicNanosReader = {
                        bootLock.lock()
                        try {
                            tickNanos += 1_000_000uL
                            tickNanos
                        } finally {
                            bootLock.unlock()
                        }
                    },
                )
            },
        )
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val access = ns.asJournalAccess()
            val room = IosSelfOwnedMasterRoom.createNewForSimulatorFixture(
                databaseDirectoryPath = ns::databaseDirectoryPath,
                verifyContinuity = ns::assertContinuity,
            )
            val credJournal = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actorId, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            try {
                // Hammer Room + credential journal + intent journal concurrently across threads (#465).
                val workers = (1..12).map { worker ->
                    async(Dispatchers.Default) {
                        repeat(15) { iteration ->
                            when ((worker + iteration) % 3) {
                                0 -> room.assertActive()
                                1 -> {
                                    val read = credJournal.read()
                                    assertTrue(read is JournalRead.Value, "Credential journal must stay available during concurrent observations")
                                    read.value.destroy()
                                }
                                else -> {
                                    val read = intentJournal.pending()
                                    assertTrue(read is JournalRead.Value, "Intent journal must stay available during concurrent observations")
                                }
                            }
                        }
                    }
                }
                workers.awaitAll()

                // All three remain healthy after heavy concurrent access.
                room.assertActive()
                assertTrue(intentJournal.pending() is JournalRead.Value)

                // A genuine boot-UUID change MUST permanently retire the shared observer across Room and journals.
                bootLock.lock()
                currentBoot = SelfOwnedIosBootSessionV1("ffffffff-0000-1111-2222-333333333333")
                bootLock.unlock()

                assertFailsWith<IllegalStateException> { room.assertActive() }
                assertTrue(credJournal.read() is JournalRead.Unavailable)
                assertTrue(intentJournal.pending() is JournalRead.Unavailable)

                // Even after restoring the original boot UUID, retirement stays permanent.
                bootLock.lock()
                currentBoot = SelfOwnedIosBootSessionV1("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")
                bootLock.unlock()
                assertFailsWith<IllegalStateException> { room.assertActive() }
                assertTrue(intentJournal.pending() is JournalRead.Unavailable)
            } finally {
                intentJournal.close()
                credJournal.close()
                room.close()
            }
        } finally {
            storageKey.close()
            ns.close()
        }
    }

    @Test
    fun iosEncryptedClientJournalsPersistRecordsAbove256KiBAndRefuseOverLimitLeavingPriorIntact() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val credOwner = LocalClientDeviceIdentity(scope, deviceId)
        val intentOwner = LocalClientIdentity(scope, actorId, deviceId)
        val credJournalId = DomainId.random()
        val intentJournalId = DomainId.random()
        val keyId = DomainId.random()
        val purpose = "journal-large-${keyId.value.take(12)}"

        val sessionId = DomainId.random()
        val accessTokenBytes = syntheticTokenBytes("ULA1", sessionId, 0x2A.toByte())
        val refreshTokenBytes = syntheticTokenBytes("ULR1", sessionId, 0x5B.toByte())
        val bootId = DomainId.random()
        val incarnationId = DomainId.random()
        val loginId = LocalLoginIdentifier("ios-large-cashier")
        val attempt = StoredLoginAttemptV1(
            id = DomainId.random(),
            login = loginId,
            binding = LocalClientAuthenticationBinding.MasterServiceIncarnation(incarnationId),
            explicitDeviceMove = false,
        )
        val largeEnrollments = List(11) { idx ->
            syntheticLargeEnrollment(scope, deviceId, grantCount = 1000, loginLabel = "ios-enroll-$idx")
        }
        val maxDocBytesList = List(MAX_CLIENT_DOCUMENTARY_SOURCES) { idx ->
            ByteArray(LocalPurchasingDocumentProfileV1.MAX_ORIGINAL_BYTES) { b ->
                (((b * 13 + idx * 31 + 7) and 0xFF)).toByte()
            }
        }
        val largeDocSources = maxDocBytesList.map { syntheticLargeDocumentarySource(intentOwner, it) }
        val fifthDocSource = syntheticLargeDocumentarySource(
            intentOwner,
            ByteArray(1024) { 0x5A.toByte() },
        )
        val opArchived = OperationId.random()
        val opPending = OperationId.random()
        val stagedArchived = syntheticStagedIntent(intentOwner, opArchived, "ARCH-01")
        val stagedPending = syntheticStagedIntent(intentOwner, opPending, "PEND-02")
        val recordedArchived = syntheticRecordedResult(intentOwner, opArchived, sequence = 11L)

        val ns1 = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val key1 = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val access1 = ns1.asJournalAccess()
            val cred1 = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwner, access1, key1, credJournalId)
            val intent1 = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(intentOwner, access1, key1, intentJournalId)
            try {
                // 1. Persist a > 256 KiB credential manifest with real 52-byte opaque tokens (#438).
                val session = StoredClientSessionV1(
                    localId = DomainId.random(),
                    identity = intentOwner,
                    login = loginId,
                    binding = LocalClientAuthenticationBinding.MasterServiceIncarnation(incarnationId),
                    sessionId = sessionId,
                    generation = SessionGeneration(1L),
                    accessExpiresAt = MonotonicMoment(bootId, 10_000L),
                    workExpiresAt = MonotonicMoment(bootId, 60_000L),
                    phase = StoredSessionPhaseV1.RETAINED,
                    originalRevoked = false,
                    access = OpaqueCredential(accessTokenBytes.copyOf()),
                    refresh = OpaqueCredential(refreshTokenBytes.copyOf()),
                )
                val initialCreds = assertIs<JournalRead.Value<StoredClientCredentials>>(cred1.read()).value
                try {
                    val nextCreds = initialCreds.next(
                        attempts = listOf(attempt),
                        sessions = listOf(session),
                        enrollments = largeEnrollments,
                    )
                    assertEquals(JournalWrite.DURABLE, cred1.replace(initialCreds.revision, nextCreds))
                } finally {
                    session.destroy()
                    initialCreds.destroy()
                }
                val sealedCredBytes = assertNotNull(
                    ns1.readJournalFile(
                        iosCredentialJournalScope(credOwner),
                        "manifest.enc",
                        MAX_CLIENT_CREDENTIAL_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES,
                    ),
                )
                assertTrue(
                    sealedCredBytes.size > 2 * 1024 * 1024,
                    "Credential journal near-limit test must exceed 2 MiB toward 4 MiB ceiling (actual=${sealedCredBytes.size})",
                )
                assertTrue(
                    sealedCredBytes.size <= MAX_CLIENT_CREDENTIAL_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES,
                    "Credential journal size must stay within exact 4 MiB + 28 ceiling",
                )

                // Over-limit credential write (> 4 MiB) MUST fail closed and leave prior durable journal intact.
                val overLimitEnrollments = List(18) { idx ->
                    syntheticLargeEnrollment(scope, deviceId, grantCount = 1000, loginLabel = "ios-over-$idx")
                }
                val currentCreds = assertIs<JournalRead.Value<StoredClientCredentials>>(cred1.read()).value
                try {
                    val overLimitCreds = currentCreds.next(enrollments = overLimitEnrollments)
                    assertEquals(JournalWrite.UNAVAILABLE, cred1.replace(currentCreds.revision, overLimitCreds))
                } finally {
                    currentCreds.destroy()
                }

                // 2. Persist 4 full-size 512 KiB documentary sources (~4.2 MiB hex-encoded JSON manifest)
                // plus an archived intent and an active pending intent (#438).
                for (source in largeDocSources) {
                    assertEquals(JournalWrite.DURABLE, intent1.saveDocumentarySource(source))
                }
                // Exceeding the bounded documentary capacity MUST fail closed leaving prior sources intact.
                assertEquals(JournalWrite.NO_CAPACITY, intent1.saveDocumentarySource(fifthDocSource))
                assertEquals(JournalWrite.DURABLE, intent1.stage(stagedArchived))
                assertEquals(JournalWrite.DURABLE, intent1.markDispatched(opArchived))
                assertEquals(JournalWrite.DURABLE, intent1.remember(opArchived, recordedArchived))
                assertEquals(JournalWrite.DURABLE, intent1.acknowledge(opArchived, recordedArchived))
                assertEquals(JournalWrite.DURABLE, intent1.stage(stagedPending))

                val sealedIntentBytes = assertNotNull(
                    ns1.readJournalFile(
                        iosIntentJournalScope(intentOwner),
                        "manifest.enc",
                        MAX_CLIENT_INTENT_MANIFEST_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES,
                    ),
                )
                assertTrue(
                    sealedIntentBytes.size > 4 * 1024 * 1024,
                    "Intent journal near-limit test must exceed 4 MiB (actual=${sealedIntentBytes.size})",
                )
                assertTrue(
                    sealedIntentBytes.size <= MAX_CLIENT_INTENT_MANIFEST_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES,
                    "Intent journal size must stay within exact manifest ceiling + 28",
                )
                // Direct over-limit writes (> MAX_CLIENT_INTENT_MANIFEST_BYTES + 28 payload and
                // > MAXIMUM_CLIENT_JOURNAL_FILE_BYTES ceiling) MUST be refused leaving prior intact.
                val manifestCeiling =
                    MAX_CLIENT_INTENT_MANIFEST_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
                assertFailsWith<IllegalArgumentException> {
                    ns1.replaceJournalFileAtomic(
                        iosIntentJournalScope(intentOwner),
                        "manifest.enc",
                        ByteArray(manifestCeiling + 1),
                        manifestCeiling,
                    )
                }
                assertFailsWith<IllegalArgumentException> {
                    ns1.replaceJournalFileAtomic(
                        iosIntentJournalScope(intentOwner),
                        "manifest.enc",
                        ByteArray(16) { 1 },
                        SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES + 1,
                    )
                }
            } finally {
                intent1.close()
                cred1.close()
            }
        } finally {
            key1.close()
            ns1.close()
        }

        // 3. Cold reopen across closed namespace and closed Keychain key handle.
        val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
        val key2 = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            val access2 = ns2.asJournalAccess()
            val cred2 = IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(credOwner, access2, key2, credJournalId)
            val intent2 = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(intentOwner, access2, key2, intentJournalId)
            try {
                val reopenedCreds = assertIs<JournalRead.Value<StoredClientCredentials>>(cred2.read()).value
                try {
                    assertEquals(1L, reopenedCreds.revision)
                    assertEquals(1, reopenedCreds.attempts.size)
                    assertEquals(attempt.id, reopenedCreds.attempts.single().id)
                    assertEquals(largeEnrollments.size, reopenedCreds.enrollments.size)
                    val reopenedSession = reopenedCreds.sessions.single()
                    assertEquals(sessionId, reopenedSession.sessionId)
                    reopenedSession.access.useBytes { assertContentEquals(accessTokenBytes, it) }
                    reopenedSession.refresh.useBytes { assertContentEquals(refreshTokenBytes, it) }
                } finally {
                    reopenedCreds.destroy()
                }

                largeDocSources.forEachIndexed { idx, expectedSource ->
                    val reopenedSource = assertNotNull(
                        assertIs<JournalRead.Value<StoredClientDocumentarySourceV1?>>(
                            intent2.documentarySource(expectedSource.documentId),
                        ).value,
                    )
                    val restoredBytes = reopenedSource.copyOriginalBytes()
                    try {
                        assertContentEquals(maxDocBytesList[idx], restoredBytes)
                    } finally {
                        restoredBytes.fill(0)
                    }
                }
                assertEquals(
                    null,
                    assertIs<JournalRead.Value<StoredClientDocumentarySourceV1?>>(
                        intent2.documentarySource(fifthDocSource.documentId),
                    ).value,
                )
                val reopenedPending = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(intent2.pending()).value
                assertEquals(listOf(opPending), reopenedPending.map { it.operationId })
                val reopenedArchived = assertNotNull(
                    assertIs<JournalRead.Value<StoredClientIntentV1?>>(intent2.find(opArchived)).value,
                )
                assertTrue(reopenedArchived.acknowledged)
                assertEquals(recordedArchived, reopenedArchived.recorded)
            } finally {
                intent2.close()
                cred2.close()
            }
        } finally {
            key2.close()
            ns2.close()
        }
    }

    @Test
    fun iosTwoActorsOnSameDeviceBranchSlotHaveIsolatedIntentJournalsAndPreserveLegacyCompatibility() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorA = DomainId.random()
        val actorB = DomainId.random()
        val ownerA = LocalClientIdentity(scope, actorA, deviceId)
        val ownerB = LocalClientIdentity(scope, actorB, deviceId)
        val journalIdA = DomainId.random()
        val journalIdB = DomainId.random()
        val keyId = DomainId.random()
        val purpose = "multi-actor-${keyId.value.take(12)}"

        val opA1 = OperationId.random()
        val opA2 = OperationId.random()
        val opB1 = OperationId.random()
        val intentA1 = syntheticStagedIntent(ownerA, opA1, "A1")
        val intentA2 = syntheticStagedIntent(ownerA, opA2, "A2")
        val intentB1 = syntheticStagedIntent(ownerB, opB1, "B1")
        val resultA1 = syntheticRecordedResult(ownerA, opA1, sequence = 1L)
        val resultB1 = syntheticRecordedResult(ownerB, opB1, sequence = 2L)

        // 1. Two distinct actors on the SAME device, branch, and slot enroll and interleave operations (#439).
        val ns1 = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val key1 = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val access1 = ns1.asJournalAccess()
            val journalA = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerA, access1, key1, journalIdA)
            val journalB = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerB, access1, key1, journalIdB)
            try {
                // Duplicate creation for either actor still fails closed.
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerA, access1, key1, journalIdA)
                }
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerB, access1, key1, journalIdB)
                }

                // Interleave stage / dispatch / remember / acknowledge across both actors.
                assertEquals(JournalWrite.DURABLE, journalA.stage(intentA1))
                assertEquals(JournalWrite.DURABLE, journalB.stage(intentB1))
                assertEquals(JournalWrite.DURABLE, journalA.markDispatched(opA1))
                assertEquals(JournalWrite.DURABLE, journalA.stage(intentA2))
                assertEquals(JournalWrite.DURABLE, journalB.markDispatched(opB1))
                assertEquals(JournalWrite.DURABLE, journalA.remember(opA1, resultA1))
                assertEquals(JournalWrite.DURABLE, journalB.remember(opB1, resultB1))
                assertEquals(JournalWrite.DURABLE, journalA.acknowledge(opA1, resultA1))
            } finally {
                journalB.close()
                journalA.close()
            }
        } finally {
            key1.close()
            ns1.close()
        }

        // 2. Cold reopen verifies complete isolation between Actor A and Actor B.
        val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
        val key2 = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            val access2 = ns2.asJournalAccess()
            val journalA = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(ownerA, access2, key2, journalIdA)
            val journalB = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(ownerB, access2, key2, journalIdB)
            try {
                val pendingA = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(journalA.pending()).value
                assertEquals(listOf(opA2), pendingA.map { it.operationId })
                val archivedA = assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journalA.find(opA1)).value)
                assertTrue(archivedA.acknowledged)
                assertNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journalA.find(opB1)).value)

                val pendingB = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(journalB.pending()).value
                assertEquals(listOf(opB1), pendingB.map { it.operationId })
                assertEquals(LocalPendingPhase.RECORDED_UNACKNOWLEDGED, pendingB.single().localPhase)
                assertNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journalB.find(opA1)).value)
                assertNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journalB.find(opA2)).value)

                assertEquals(JournalWrite.DURABLE, journalB.acknowledge(opB1, resultB1))
            } finally {
                journalB.close()
                journalA.close()
            }

            // 3. Preserve compatibility with an existing legacy slot-root journal for Actor A while
            // allowing Actor B to enroll in its isolated per-owner scope on the same slot (#439).
            val legacyBase = freshContainerBase()
            val legacyNs = IosSimulatorFixtureNamespace.createNew(expected, slot, legacyBase)
            try {
                val maxManifest = MAX_CLIENT_INTENT_MANIFEST_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
                val maxEntry = MAX_CLIENT_ENTRY_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
                val scopeA = iosIntentJournalScope(ownerA)
                val seedManifest = assertNotNull(ns2.readJournalFile(scopeA, "manifest.enc", maxManifest))
                val seedArchive = assertNotNull(ns2.readJournalFile(scopeA, "archive-${opA1.value}.enc", maxEntry))
                legacyNs.replaceLegacyRootJournalFileAtomic("ios-client-intents.manifest.enc", seedManifest, maxManifest)
                legacyNs.createExclusiveLegacyRootJournalFile(
                    "ios-client-intent-archive-${opA1.value}.enc",
                    seedArchive,
                    maxEntry,
                )

                val legacyAccess = legacyNs.asJournalAccess()
                val differentJournalIdA = DomainId.random()
                // Before legacy ownership is positively verified, createNew MUST fail closed for
                // both same-owner (same or different journalId) and another actor — never treating
                // failed authentication as evidence of a different owner (#439).
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerA, legacyAccess, key2, journalIdA)
                }
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerA, legacyAccess, key2, differentJournalIdA)
                }
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerB, legacyAccess, key2, journalIdB)
                }
                // Actor A opens its existing legacy slot-root journal cleanly and records positive ownership.
                val legacyJournalA = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(
                    ownerA, legacyAccess, key2, journalIdA,
                )
                // Even AFTER positive ownership verification, same-owner createNew with a CHANGED journalId
                // MUST still fail closed and never write an empty scoped manifest hiding legacy history (#439).
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(ownerA, legacyAccess, key2, differentJournalIdA)
                }
                assertEquals(null, legacyNs.readJournalFile(scopeA, "manifest.enc", maxManifest))
                // Actor B now has positive ownership evidence (ownerA != ownerB) and enrolls in its
                // isolated per-owner scope without colliding with Actor A's legacy root journal!
                val scopedJournalB = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                    ownerB, legacyAccess, key2, journalIdB,
                )
                try {
                    val legacyPendingA = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(legacyJournalA.pending()).value
                    assertEquals(listOf(opA2), legacyPendingA.map { it.operationId })
                    assertTrue(
                        assertNotNull(
                            assertIs<JournalRead.Value<StoredClientIntentV1?>>(legacyJournalA.find(opA1)).value,
                        ).acknowledged,
                    )
                    assertEquals(JournalWrite.DURABLE, scopedJournalB.stage(intentB1))
                } finally {
                    scopedJournalB.close()
                    legacyJournalA.close()
                }
                // Cold reopen of Actor A with its original journalId MUST still reach both pending & archived records.
                val reopenedLegacyA = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(
                    ownerA, legacyAccess, key2, journalIdA,
                )
                try {
                    assertEquals(
                        listOf(opA2),
                        assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(reopenedLegacyA.pending()).value.map { it.operationId },
                    )
                    assertTrue(
                        assertNotNull(
                            assertIs<JournalRead.Value<StoredClientIntentV1?>>(reopenedLegacyA.find(opA1)).value,
                        ).acknowledged,
                    )
                } finally {
                    reopenedLegacyA.close()
                }

                // 4. Same-owner changed-journal-ID regression on the legacy Credential journal fallback (#439).
                val credOwnerA = LocalClientDeviceIdentity(scope, deviceId)
                val credOwnerB = LocalClientDeviceIdentity(scope, DomainId.random())
                val credJournalIdA = DomainId.random()
                val credJournalIdADifferent = DomainId.random()
                val credJournalIdB = DomainId.random()
                val credSeedNs = IosSimulatorFixtureNamespace.createNew(expected, slot, freshContainerBase())
                val seedCredBytes: ByteArray
                try {
                    val seedCredJournal = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                        credOwnerA, credSeedNs.asJournalAccess(), key2, credJournalIdA,
                    )
                    try {
                        val init = assertIs<JournalRead.Value<StoredClientCredentials>>(seedCredJournal.read()).value
                        try {
                            val attemptA = StoredLoginAttemptV1(
                                id = DomainId.random(),
                                login = LocalLoginIdentifier("legacy-cred-owner"),
                                binding = LocalClientAuthenticationBinding.MasterServiceIncarnation(DomainId.random()),
                                explicitDeviceMove = false,
                            )
                            assertEquals(JournalWrite.DURABLE, seedCredJournal.replace(init.revision, init.next(attempts = listOf(attemptA))))
                        } finally {
                            init.destroy()
                        }
                    } finally {
                        seedCredJournal.close()
                    }
                    val maxCred = MAX_CLIENT_CREDENTIAL_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
                    seedCredBytes = assertNotNull(
                        credSeedNs.readJournalFile(iosCredentialJournalScope(credOwnerA), "manifest.enc", maxCred),
                    )
                } finally {
                    credSeedNs.close()
                }
                val maxCred = MAX_CLIENT_CREDENTIAL_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
                legacyNs.replaceLegacyRootJournalFileAtomic("ios-client-credentials.manifest.enc", seedCredBytes, maxCred)
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwnerA, legacyAccess, key2, credJournalIdADifferent)
                }
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwnerB, legacyAccess, key2, credJournalIdB)
                }
                val legacyCredA = IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(
                    credOwnerA, legacyAccess, key2, credJournalIdA,
                )
                try {
                    val credsA = assertIs<JournalRead.Value<StoredClientCredentials>>(legacyCredA.read()).value
                    try { assertEquals(1L, credsA.revision); assertEquals(1, credsA.attempts.size) } finally { credsA.destroy() }
                } finally {
                    legacyCredA.close()
                }
                // Changed journalId for same legacy owner MUST still fail closed and never shadow original history.
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwnerA, legacyAccess, key2, credJournalIdADifferent)
                }
                assertEquals(null, legacyNs.readJournalFile(iosCredentialJournalScope(credOwnerA), "manifest.enc", maxCred))
                // Distinct device/owner on the same slot can enroll after positive legacy ownership verification.
                val scopedCredB = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                    credOwnerB, legacyAccess, key2, credJournalIdB,
                )
                scopedCredB.close()
                val reopenedLegacyCredA = IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(
                    credOwnerA, legacyAccess, key2, credJournalIdA,
                )
                try {
                    val credsA2 = assertIs<JournalRead.Value<StoredClientCredentials>>(reopenedLegacyCredA.read()).value
                    try { assertEquals(1L, credsA2.revision); assertEquals(1, credsA2.attempts.size) } finally { credsA2.destroy() }
                } finally {
                    reopenedLegacyCredA.close()
                }
            } finally {
                legacyNs.close()
            }
        } finally {
            key2.close()
            ns2.close()
        }
    }

    @Test
    fun iosMasterRuntimeDrainsInFlightEndpointHandlesInterruptedAndFailingCloseAndRefusesLateAttach() = runBlocking {
        withTimeout(60_000L) {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actor1 = DomainId.random()
        val actor2 = DomainId.random()
        val storageKeyId = DomainId.random()
        val pepperKeyId = DomainId.random()
        val signingKeyId = DomainId.random()
        val wrongSigningKeyId = DomainId.random()
        val bootId = DomainId.random()
        val issuerContextId = DomainId.random()

        val ns = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, "m442-s-${storageKeyId.value.take(8)}", storageKeyId, null)
        val pepperKey = IosSelfOwnedStorageKey.createNew(slot, "m442-p-${pepperKeyId.value.take(8)}", pepperKeyId, null)
        val signingKey = IosSelfOwnedSigningKey.createAfterForcedIntent(
            IosSelfOwnedSigningKeyBinding(slot, DomainId.random(), signingKeyId, null),
            SelfOwnedKeyProtectionV1.OS_ISOLATED,
        )
        val wrongSigningKey = IosSelfOwnedSigningKey.createAfterForcedIntent(
            IosSelfOwnedSigningKeyBinding(slot, DomainId.random(), wrongSigningKeyId, null),
            SelfOwnedKeyProtectionV1.OS_ISOLATED,
        )
        val originalCustody = IosMasterOriginalKeyCustody(signingKey, storageKeyId)
        val wrongCustody = IosMasterOriginalKeyCustody(wrongSigningKey, storageKeyId)
        val boundRoom: com.ukkera.pos.database.IosMasterOriginalDatabaseBindingV1
        try {
            val access = ns.asJournalAccess()
            val room = IosSelfOwnedMasterRoom.createNewForSimulatorFixture(
                databaseDirectoryPath = ns::databaseDirectoryPath,
                verifyContinuity = ns::assertContinuity,
                originalKeyCustody = originalCustody,
            )
            boundRoom = room.originalBinding()
            val credJournal = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal1 = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actor1, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val lateIntentJournal = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actor2, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val sdkIdentity = IosKeychainSdkIdentityStore(slot, DomainId.random(), null)
            val peer = LocalAuthenticatedPeer(
                connectionId = DomainId.random(),
                scope = scope,
                deviceId = deviceId,
                publicKeyIdentifier = "ios-sim-master-442-${deviceId.value.take(8)}",
                publicFingerprint = null,
                currentLifetime = { true },
            )
            val boot = IosOriginalBootSession.observe()
            val inFlightEntered = CompletableDeferred<Unit>()
            val allowInFlightFinish = CompletableDeferred<Unit>()
            val testStateLock = NSLock()
            var blockFirstObservation = true
            var failActorClose = true
            var actorCloseAttempts = 0
            var roomCloseObservedOrder = 0
            var eventSeq = 0
            var workerFinishedOrder = 0
            fun <T> withTestLock(block: () -> T): T {
                testStateLock.lock()
                return try { block() } finally { testStateLock.unlock() }
            }

            val runtime = IosLocalMasterBranchRuntime.composeForSimulatorFixture(
                scope = scope,
                serviceIncarnationId = DomainId.random(),
                masterRoom = room,
                sdkIdentity = sdkIdentity,
                credentialJournal = credJournal,
                signatures = UnavailableCompanyPublicationSignatureVerifier,
                labels = LocalBranchDisplayLabels(scope, "Synthetic iOS Company", "Synthetic iOS Branch"),
                localPeer = peer,
                compositionMode = LocalSetupCompositionMode.TRAINING,
                closeActorJournalStep = { j ->
                    val shouldFail = withTestLock {
                        actorCloseAttempts += 1
                        failActorClose
                    }
                    if (shouldFail) {
                        error("simulated actor journal close fault")
                    }
                    j.close()
                },
                closeMasterRoomStep = { r ->
                    withTestLock { roomCloseObservedOrder = ++eventSeq }
                    r.close()
                },
                endpointFactory = { handlers, readHandlers, stockProjection ->
                    room.composeMasterEndpointForSimulatorFixture(
                        scope = scope,
                        authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1L)),
                        storageKey = storageKey,
                        storageKeyReference = ProtectedStorageKeyReference(storageKeyId),
                        pepperKey = pepperKey,
                        pepperReference = ProtectedPepperReference(pepperKeyId),
                        handlers = handlers,
                        readHandlers = readHandlers,
                        environment = {
                            LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, boot.elapsedMillis()))
                        },
                        peers = { id ->
                            val shouldBlock = withTestLock {
                                if (blockFirstObservation && id == peer.connectionId) {
                                    blockFirstObservation = false
                                    true
                                } else {
                                    false
                                }
                            }
                            if (shouldBlock) {
                                inFlightEntered.complete(Unit)
                                var spins = 0
                                while (!allowInFlightFinish.isCompleted && spins < 2_000) {
                                    usleep(5_000u)
                                    spins += 1
                                }
                                withTestLock { workerFinishedOrder = ++eventSeq }
                            }
                            if (id == peer.connectionId) peer else null
                        },
                        runtime = UnqualifiedMasterRuntime,
                        clock = { UtcInstant(Instant.fromEpochMilliseconds(1_760_000_000_000L)) },
                        retirement = { _ -> },
                        stockProjection = stockProjection,
                    )
                },
            )

            try {
                runtime.attachActorIntentJournal(intentJournal1)
                assertEquals(1, runtime.retainedActorJournalCount())

                // 1. Start a genuine in-flight Master endpoint worker request.
                val inFlightCall = async(Dispatchers.Default) {
                    runtime.endpoint.signIn(
                        connectionId = peer.connectionId,
                        login = LocalLoginIdentifier("in-flight-ios-cashier"),
                        password = "SyntheticPassword123!".toCharArray(),
                        explicitDeviceMove = false,
                    )
                }
                withTimeout(15_000L) { inFlightEntered.await() }

                // 2-3. Run TWO concurrent close() callers inside supervisorScope so cancelling close1
                // and failing close2 never cancels the outer test scope (#442).
                supervisorScope {
                    val close1 = async(Dispatchers.Default) { runtime.close() }
                    var waited = 0
                    while (runtime.endpoint.health.value == LocalMasterEndpointHealth.ACTIVE && waited < 200) {
                        delay(10)
                        waited += 1
                    }
                    assertEquals(
                        LocalMasterEndpointHealth.STOPPING,
                        runtime.endpoint.health.value,
                        "Master runtime close must call endpoint.stopAccepting() immediately",
                    )
                    val close2 = async(Dispatchers.Default) { runtime.close() }
                    delay(40)

                    // Room MUST stay open while in-flight worker is still draining; late attach MUST fail closed.
                    room.assertActive()
                    assertFailsWith<IllegalStateException> {
                        runtime.attachActorIntentJournal(lateIntentJournal)
                    }

                    // Interrupt close1 while worker is still running -> BOTH concurrent callers observe
                    // the same cancellation failure, Room stays open, and actor journal stays retained (#442).
                    close1.cancel(CancellationException("simulated interrupted close"))
                    assertFailsWith<CancellationException> { close1.await() }
                    assertFailsWith<CancellationException> { close2.await() }
                }
                room.assertActive()
                assertEquals(0, withTestLock { roomCloseObservedOrder }, "Room must never close before endpoint quiescence")
                assertEquals(1, runtime.retainedActorJournalCount(), "Interrupted close must retain actor journals")
                assertFailsWith<IllegalStateException> {
                    runtime.attachActorIntentJournal(lateIntentJournal)
                }

                // 4. Release the in-flight worker; now close() drains endpoint, closes Room AFTER worker
                // completes, and fails on the failing actor journal while retaining it (#442).
                allowInFlightFinish.complete(Unit)
                withTimeout(15_000L) { inFlightCall.await() }

                val failingClose1 = assertFailsWith<IllegalStateException> { runtime.close() }
                assertTrue(failingClose1.message?.contains("simulated actor journal close fault") == true)
                val observedWorker = withTestLock { workerFinishedOrder }
                val observedRoom = withTestLock { roomCloseObservedOrder }
                assertTrue(
                    observedWorker in 1 until observedRoom,
                    "Master endpoint worker must finish quiescence BEFORE masterRoom.close() (worker=$observedWorker room=$observedRoom)",
                )
                assertEquals(1, runtime.retainedActorJournalCount(), "Failed child journal must remain retained")

                // 5. Second close() while child is still failing MUST report failure, never return normally (#442).
                val failingClose2 = assertFailsWith<IllegalStateException> { runtime.close() }
                assertTrue(failingClose2.message?.contains("simulated actor journal close fault") == true)
                assertEquals(2, withTestLock { actorCloseAttempts })
                assertEquals(1, runtime.retainedActorJournalCount())

                // 6. Once the retained failing child resolves, subsequent close() completes cleanly and is idempotent.
                withTestLock { failActorClose = false }
                runtime.close()
                assertEquals(3, withTestLock { actorCloseAttempts })
                assertEquals(0, runtime.retainedActorJournalCount())
                runtime.close()
                assertEquals(3, withTestLock { actorCloseAttempts })
            } finally {
                allowInFlightFinish.complete(Unit)
                lateIntentJournal.close()
            }
        } finally {
            wrongSigningKey.close()
            signingKey.close()
            pepperKey.close()
            storageKey.close()
            ns.close()
        }

        // Verify real Keychain signing-key binding on cold reopen (#441): wrong signing key refuses untouched,
        // original signing key succeeds.
        val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
        val signingKey2 = IosSelfOwnedSigningKey.reopenExistingOnly(
            IosSelfOwnedSigningKeyBinding(slot, signingKey.binding.rootId, signingKeyId, null),
            SelfOwnedKeyProtectionV1.OS_ISOLATED,
        )
        val wrongSigningKey2 = IosSelfOwnedSigningKey.reopenExistingOnly(
            IosSelfOwnedSigningKeyBinding(slot, wrongSigningKey.binding.rootId, wrongSigningKeyId, null),
            SelfOwnedKeyProtectionV1.OS_ISOLATED,
        )
        try {
            assertFailsWith<IllegalStateException> {
                IosSelfOwnedMasterRoom.openExistingForSimulatorFixture(
                    databaseDirectoryPath = ns2::databaseDirectoryPath,
                    verifyContinuity = ns2::assertContinuity,
                    expectedBinding = boundRoom,
                    originalKeyCustody = IosMasterOriginalKeyCustody(wrongSigningKey2, storageKeyId),
                )
            }
            val reopenedRoom = IosSelfOwnedMasterRoom.openExistingForSimulatorFixture(
                databaseDirectoryPath = ns2::databaseDirectoryPath,
                verifyContinuity = ns2::assertContinuity,
                expectedBinding = boundRoom,
                originalKeyCustody = IosMasterOriginalKeyCustody(signingKey2, storageKeyId),
            )
            reopenedRoom.close()
        } finally {
            wrongSigningKey2.close()
            signingKey2.close()
            ns2.close()
        }
        }
    }

    @Test
    fun iosLocalClientBranchRuntimeSerializesAttachAndPreservesUncertainRetirementUntilResolved() = runBlocking {
        withTimeout(60_000L) {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actor1 = DomainId.random()
        val actor2 = DomainId.random()
        val keyId = DomainId.random()

        val ns = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, "c442-${keyId.value.take(10)}", keyId, null)
        try {
            val access = ns.asJournalAccess()
            val credJournal = IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal1 = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actor1, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val lateIntentJournal = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                owner = LocalClientIdentity(scope, actor2, deviceId),
                namespace = access,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val sdkIdentity = IosKeychainSdkIdentityStore(slot, DomainId.random(), null)

            val closeEntered = CompletableDeferred<Unit>()
            val allowActorCloseProceed = CompletableDeferred<Unit>()
            var failActorClose = true
            var failNamespaceClose = true
            var nsCloseCalls = 0

            val runtime = IosLocalClientBranchRuntime.composeForSimulatorFixture(
                scope = scope,
                deviceId = deviceId,
                assertNamespaceContinuity = ns::assertContinuity,
                closeClientNamespace = {
                    nsCloseCalls += 1
                    if (failNamespaceClose) error("simulated client namespace close fault")
                    ns.close()
                },
                sdkIdentity = sdkIdentity,
                credentialJournal = credJournal,
                compositionMode = LocalSetupCompositionMode.TRAINING,
                closeActorJournalStep = { j ->
                    closeEntered.complete(Unit)
                    allowActorCloseProceed.await()
                    if (failActorClose) error("simulated client actor journal close fault")
                    j.close()
                },
            )
            try {
                runtime.attachActorIntentJournal(intentJournal1)
                assertEquals(1, runtime.retainedActorJournalCount())

                // Start two concurrent close() callers inside supervisorScope so closeA's simulated
                // IllegalStateException never cancels closeB or the outer test scope (#442).
                supervisorScope {
                    val closeA = async(Dispatchers.Default) { runtime.close() }
                    withTimeout(15_000L) { closeEntered.await() }
                    val closeB = async(Dispatchers.Default) { runtime.close() }
                    delay(30)

                    // Late attachment and connection updates MUST be refused while retiring (#442).
                    assertFailsWith<IllegalStateException> { runtime.updateConnection(null) }
                    assertFailsWith<IllegalStateException> { runtime.attachActorIntentJournal(lateIntentJournal) }

                    // Release actor close so it fails -> BOTH concurrent callers observe the same failure!
                    allowActorCloseProceed.complete(Unit)
                    val errA = assertFailsWith<IllegalStateException> { closeA.await() }
                    val errB = assertFailsWith<IllegalStateException> { closeB.await() }
                    assertTrue(errA.message?.contains("simulated client actor journal close fault") == true)
                    assertTrue(errB.message?.contains("simulated client actor journal close fault") == true)
                }
                assertEquals(1, runtime.retainedActorJournalCount(), "Failing actor journal must stay retained")
                assertEquals(1, nsCloseCalls)

                // Second close() when actor journal succeeds but namespace still fails MUST still throw (#442).
                failActorClose = false
                val errSecond = assertFailsWith<IllegalStateException> { runtime.close() }
                assertTrue(errSecond.message?.contains("simulated client namespace close fault") == true)
                assertEquals(0, runtime.retainedActorJournalCount())
                assertEquals(2, nsCloseCalls)

                // Third close() once namespace resolves completes cleanly and becomes idempotent.
                failNamespaceClose = false
                runtime.close()
                assertEquals(3, nsCloseCalls)
                runtime.close()
                assertEquals(3, nsCloseCalls)
            } finally {
                allowActorCloseProceed.complete(Unit)
                lateIntentJournal.close()
            }
        } finally {
            storageKey.close()
            runCatching { ns.close() }
        }
        }
    }

    @Test
    fun iosEncryptedClientIntentJournalPrunesSegmentsOlderThanCutoffAndSurvivesColdReopen() = runBlocking {
        val base = freshContainerBase()
        val slot = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, LocalTrainingCompositionSlot.TRAINING_2)
        val expected = syntheticAppIdentity()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val intentOwner = LocalClientIdentity(scope, actorId, deviceId)
        val intentJournalId = DomainId.random()
        val keyId = DomainId.random()
        val purpose = "ios-prune-${keyId.value.take(12)}"

        val oldTime = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")
        val recentTime = UtcInstant.parseCanonical("2026-12-01T00:00:00Z")
        val cutoff = UtcInstant.parseCanonical("2026-09-01T00:00:00Z")
        val oldOps = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) { OperationId.random() }
        val recentOps = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) { OperationId.random() }
        val pendingOp = OperationId.random()

        val ns1 = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
        val key1 = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val journal = IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                intentOwner,
                ns1.asJournalAccess(),
                key1,
                intentJournalId,
            )
            try {
                var seq = 1L
                for ((idx, opId) in oldOps.withIndex()) {
                    val staged = syntheticStagedIntent(intentOwner, opId, "OLD-$idx")
                    val rec = syntheticRecordedResult(intentOwner, opId, seq++).copy(recordedAt = oldTime)
                    assertEquals(JournalWrite.DURABLE, journal.stage(staged))
                    assertEquals(JournalWrite.DURABLE, journal.markDispatched(opId))
                    assertEquals(JournalWrite.DURABLE, journal.remember(opId, rec))
                    assertEquals(JournalWrite.DURABLE, journal.acknowledge(opId, rec))
                }
                for ((idx, opId) in recentOps.withIndex()) {
                    val staged = syntheticStagedIntent(intentOwner, opId, "NEW-$idx")
                    val rec = syntheticRecordedResult(intentOwner, opId, seq++).copy(recordedAt = recentTime)
                    assertEquals(JournalWrite.DURABLE, journal.stage(staged))
                    assertEquals(JournalWrite.DURABLE, journal.markDispatched(opId))
                    assertEquals(JournalWrite.DURABLE, journal.remember(opId, rec))
                    assertEquals(JournalWrite.DURABLE, journal.acknowledge(opId, rec))
                }
                assertEquals(JournalWrite.DURABLE, journal.stage(syntheticStagedIntent(intentOwner, pendingOp, "PEND")))

                val pruner = com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner {
                    listOfNotNull(journal.clientArchivePrunerOrNull())
                }
                val pruned = assertIs<com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Pruned>(
                    pruner.pruneOlderThan(cutoff = cutoff, minimumRetainedSegments = 1),
                )
                assertEquals(1L, pruned.prunedSegmentCount)
                assertEquals(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT.toLong(), pruned.prunedOperationCount)
                assertTrue(pruned.reclaimedBytes > 0L)

                assertEquals(
                    com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.NothingEligible,
                    pruner.pruneOlderThan(cutoff = cutoff, minimumRetainedSegments = 1),
                )
            } finally {
                journal.close()
            }
        } finally {
            key1.close()
            ns1.close()
        }

        val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
        val key2 = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            val reopened = IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(
                intentOwner,
                ns2.asJournalAccess(),
                key2,
                intentJournalId,
            )
            try {
                val pending = reopened.pending()
                assertTrue(pending is JournalRead.Value && pending.value.map { it.operationId } == listOf(pendingOp))
                val recentFound = reopened.find(recentOps.first())
                assertTrue(recentFound is JournalRead.Value && recentFound.value != null)
                val oldFound = reopened.find(oldOps.first())
                assertTrue(oldFound is JournalRead.Value && oldFound.value == null)
            } finally {
                reopened.close()
            }
        } finally {
            key2.close()
            ns2.close()
        }
    }
}
