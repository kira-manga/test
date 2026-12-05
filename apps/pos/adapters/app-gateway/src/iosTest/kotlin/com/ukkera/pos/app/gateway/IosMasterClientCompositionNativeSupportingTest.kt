package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.catalog.store.UnavailableCompanyPublicationSignatureVerifier
import com.ukkera.pos.database.IosSelfOwnedMasterRoom
import com.ukkera.pos.database.UnqualifiedMasterRuntime
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosKeychainSdkIdentityStore
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Real iOS Simulator native composition tests covering:
 * - #251 (`IosEncryptedClientCredentialJournal` + `IosEncryptedClientIntentJournal` encrypted custody & cold reopen)
 * - #252 (`IosLocalMasterBranchRuntime` genuine Room v10 + Keychain + journal composition)
 * - #253 (`IosLocalClientBranchRuntime` Client-only LAN composition with zero Master Room custody)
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

        val ns1 = IosSelfOwnedOriginalNamespace.createNew(expected, slot, base, requirePhysicalDeviceIdentity = false)
        val key1 = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            // openExisting MUST fail closed before creation.
            assertFailsWith<IllegalStateException> {
                IosEncryptedClientCredentialJournal.openExisting(credOwner, ns1, key1, credJournalId)
            }
            assertFailsWith<IllegalStateException> {
                IosEncryptedClientIntentJournal.openExisting(intentOwner, ns1, key1, intentJournalId)
            }

            val cred1 = IosEncryptedClientCredentialJournal.createNew(credOwner, ns1, key1, credJournalId)
            val intent1 = IosEncryptedClientIntentJournal.createNew(intentOwner, ns1, key1, intentJournalId)
            try {
                // Duplicate createNew MUST fail closed.
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientCredentialJournal.createNew(credOwner, ns1, key1, credJournalId)
                }
                assertFailsWith<IllegalStateException> {
                    IosEncryptedClientIntentJournal.createNew(intentOwner, ns1, key1, intentJournalId)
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
        val ns2 = IosSelfOwnedOriginalNamespace.openExisting(expected, slot, base, requirePhysicalDeviceIdentity = false)
        val key2 = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            val cred2 = IosEncryptedClientCredentialJournal.openExisting(credOwner, ns2, key2, credJournalId)
            val intent2 = IosEncryptedClientIntentJournal.openExisting(intentOwner, ns2, key2, intentJournalId)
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

        val ns = IosSelfOwnedOriginalNamespace.createNew(expected, slot, base, requirePhysicalDeviceIdentity = false)
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        try {
            val sdkIdentity = IosKeychainSdkIdentityStore(slot, DomainId.random(), appIdGroup = null)
            val credJournal = IosEncryptedClientCredentialJournal.createNew(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = ns,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal = IosEncryptedClientIntentJournal.createNew(
                owner = LocalClientIdentity(scope, actorId, deviceId),
                namespace = ns,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val runtime = IosLocalClientBranchRuntime.compose(
                scope = scope,
                deviceId = deviceId,
                clientNamespace = ns,
                sdkIdentity = sdkIdentity,
                credentialJournal = credJournal,
                compositionMode = LocalSetupCompositionMode.TRAINING,
            )
            try {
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
    fun iosLocalMasterBranchRuntimeComposesRoomV10AndJournals() = runBlocking {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = trainingSlot1()
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val actorId = DomainId.random()
        val storageKeyId = DomainId.random()
        val pepperKeyId = DomainId.random()

        val ns = IosSelfOwnedOriginalNamespace.createNew(expected, slot, base, requirePhysicalDeviceIdentity = false)
        val storageKey = IosSelfOwnedStorageKey.createNew(slot, "master-s-${storageKeyId.value.take(10)}", storageKeyId, appIdGroup = null)
        val pepperKey = IosSelfOwnedStorageKey.createNew(slot, "master-p-${pepperKeyId.value.take(10)}", pepperKeyId, appIdGroup = null)
        val dbPath: String
        try {
            val room = IosSelfOwnedMasterRoom.createNew(ns)
            dbPath = room.databasePath
            val sdkIdentity = IosKeychainSdkIdentityStore(slot, DomainId.random(), appIdGroup = null)
            val credJournal = IosEncryptedClientCredentialJournal.createNew(
                owner = LocalClientDeviceIdentity(scope, deviceId),
                namespace = ns,
                storageKey = storageKey,
                journalId = DomainId.random(),
            )
            val intentJournal = IosEncryptedClientIntentJournal.createNew(
                owner = LocalClientIdentity(scope, actorId, deviceId),
                namespace = ns,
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
            val runtime = IosLocalMasterBranchRuntime.compose(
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
        val ns2 = IosSelfOwnedOriginalNamespace.openExisting(expected, slot, base, requirePhysicalDeviceIdentity = false)
        try {
            val room2 = IosSelfOwnedMasterRoom.openExisting(ns2)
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
}
