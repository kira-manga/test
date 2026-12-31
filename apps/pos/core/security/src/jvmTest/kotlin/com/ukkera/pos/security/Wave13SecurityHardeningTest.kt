package com.ukkera.pos.security

import com.ukkera.pos.security.desktopseamv2.DesktopSeamV2Double
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Wave13SecurityHardeningTest {
    private val installerSecret = "synthetic-installer-pass"
    private val headSecret = "synthetic-head-pass-2026"
    private var seq = 90_000

    private fun id() = DomainId("00000000-0000-4000-8000-%012x".format(seq++))

    private fun newP256KeyPair() = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

    private fun foundedSeam(): DesktopSeamV2Double = DesktopSeamV2Double().also { seam ->
        val work = seam.openWork()
        try {
            val core = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, seam.keys, work)
            val facts = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1("Synthetic Wave13 Co", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                "Synthetic Head",
                "head.one",
                LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                LocalCompanyHeadPurposeV1.entries.toSet(),
            )
            core.completeNewCompanyAndHead(
                core.prepareNewCompanyAndHead(facts),
                installerSecret.toCharArray(),
                headSecret.toCharArray(),
            )
        } finally {
            seam.closeWork(work)
        }
    }

    @Test
    fun interBranchTransferCryptoVerifiesRouteAuthorizationAndCommitSignatures() {
        val rootKp = newP256KeyPair()
        val srcKp = newP256KeyPair()
        val dstKp = newP256KeyPair()
        val rootPoint = JvmP256Primitives.point(rootKp.public as ECPublicKey)
        val srcPointHex = P256LowSCodec.bytesToHex(JvmP256Primitives.point(srcKp.public as ECPublicKey))
        val dstPointHex = P256LowSCodec.bytesToHex(JvmP256Primitives.point(dstKp.public as ECPublicKey))

        val orgId = id()
        val companyId = id()
        val rootId = id()
        val rootDigest = sha256("synthetic-root-doc".encodeToByteArray())
        val auth = LocalInterBranchRouteAuthorizationV1(
            routeAuthorizationId = id(),
            rootId = rootId,
            rootDocumentDigest = rootDigest,
            source = LocalInterBranchRouteMasterV1(orgId, companyId, id(), id(), Revision(1L), srcPointHex),
            destination = LocalInterBranchRouteMasterV1(orgId, companyId, id(), id(), Revision(1L), dstPointHex),
        )
        val routeMsg = LocalInterBranchRouteCodecV1.signingMessage(auth)
        val routeSig = JvmP256Primitives.sign(rootKp.private, routeMsg)
        val signed = SignedInterBranchRouteAuthorizationV1(auth, P256LowSCodec.bytesToHex(routeSig))

        assertTrue(InterBranchTransferCryptoV1.verifyRouteAuthorization(signed, rootPoint, rootId, rootDigest))
        assertTrue(InterBranchTransferSignatureVerifierV1.verifyRouteAuthorization(signed, rootPoint, rootId, rootDigest))
        assertFalse(InterBranchTransferCryptoV1.verifyRouteAuthorization(signed, rootPoint, id(), rootDigest))
        assertFalse(
            InterBranchTransferCryptoV1.verifyRouteAuthorization(
                signed,
                rootPoint,
                rootId,
                sha256("other-root".encodeToByteArray()),
            ),
        )
        assertFalse(
            InterBranchTransferCryptoV1.verifyRouteAuthorization(
                signed,
                JvmP256Primitives.point(srcKp.public as ECPublicKey),
                rootId,
                rootDigest,
            ),
        )

        val commitMsg = (INTER_BRANCH_COMMIT_DOMAIN_V1 + "{\"transfer\":\"synthetic\"}").encodeToByteArray()
        val commitSigHex = P256LowSCodec.bytesToHex(JvmP256Primitives.sign(srcKp.private, commitMsg))
        assertTrue(InterBranchTransferCryptoV1.verifyCommitSignature(srcPointHex, commitMsg, commitSigHex))
        assertTrue(InterBranchTransferSignatureVerifierV1.verifyCommitSignature(srcPointHex, commitMsg, commitSigHex))
        assertFalse(InterBranchTransferCryptoV1.verifyCommitSignature(dstPointHex, commitMsg, commitSigHex))
        assertFalse(InterBranchTransferCryptoV1.verifyCommitSignature(srcPointHex, "wrong-domain".encodeToByteArray(), commitSigHex))
    }

    @Test
    fun businessPublicationLedgerExceeding64KiBReadsBackCleanly() {
        val seam = foundedSeam()
        val work = seam.openWork()
        try {
            val gate = AndroidLocalCompanyIssuanceGate()
            val custody = SelfOwnedDesktopCompanyCustodyV2(seam.environment, seam.store, seam.keys, work, gate)
            val original = checkNotNull(custody.companyOriginal())
            val company = CompanyScope(original.original.organizationId, original.original.companyId)
            val payload = ByteArray(14_000) { (0x41 + (it % 26)).toByte() }
            var current = custody.readBusinessPublications()
            // Add 6 prepared publications (~84 KiB plaintext > 65,536 byte default SelfOwnedOctetsV1 limit).
            repeat(6) { idx ->
                val content = (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "item-$idx-" + payload.decodeToString()).encodeToByteArray()
                val record = NativeCompanyBusinessPublicationRecordV1(
                    originalActionId = id(),
                    company = company,
                    kind = CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publicationId = id(),
                    entityId = id(),
                    keyId = id(),
                    content = SelfOwnedOctetsV1(content, CompanyBusinessPublicationProfileV1.MAXIMUM_CONTENT_BYTES),
                    digest = sha256(content),
                    phase = CompanyBusinessPublicationPhase.PREPARED,
                )
                val next = current?.next(record) ?: NativeCompanyBusinessPublicationStateV1(0L, listOf(record))
                current = custody.retainBusinessPublications(next)
            }
            val envelopeSize = checkNotNull(seam.businessPublicationBytes).size
            assertTrue(envelopeSize > 65_536, "Expected business publication envelope > 64 KiB, got $envelopeSize bytes")
            // Cold readback on a fresh custody instance AND cached readback on same instance must both succeed.
            val freshCustody = SelfOwnedDesktopCompanyCustodyV2(seam.environment, seam.store, seam.keys, work, gate)
            val readCold = assertNotNull(freshCustody.readBusinessPublications())
            assertEquals(6, readCold.records.size)
            val readCached = assertNotNull(freshCustody.readBusinessPublications())
            assertEquals(readCold, readCached)
        } finally {
            seam.closeWork(work)
        }
    }

    @Test
    fun desktopLocalProvisionerV2SupportsPendingBranchWithMultipleAllocations() {
        val seam = foundedSeam()
        val work = seam.openWork()
        try {
            val core = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, seam.keys, work)
            val fingerprint = JvmP256Primitives.rootFingerprint(seam.keys.rootBody())
            // Allocate and issue founding branch (serial == 1).
            val branch1 = core.prepareOriginalBranch("Main Branch", fingerprint)
            core.issueOriginalPreparation(branch1, "installer.one", installerSecret.toCharArray())
            // Allocate additional branch (serial == 2) on a separate target identity.
            val secondTarget = N.binding(
                SelfOwnedMacServiceIdentityV2(
                    "com.ukkera.pos.desktop.branch2",
                    "TEAM987654",
                    "b".repeat(64),
                ),
            )
            val branch2 = core.prepareAdditionalBranch("Second Branch", secondTarget, fingerprint)
            assertEquals(SelfOwnedDesktopActionKindV2.PREPARE_ADDITIONAL_BRANCH, branch2.kind)

            // DesktopLocalProvisionerV2.inspect() and prepareBranchWithEnrolledCompany() must resolve serial == 1 cleanly.
            val provisioner = DesktopLocalProvisionerV2(seam.environment, seam.store, seam.keys, work)
            val inspection = runBlocking { provisioner.inspect() }
            val enrolled = assertIs<LocalProvisionerInspection.Enrolled>(inspection)
            assertTrue(enrolled.originalGrantRetained)
            assertEquals("Main Branch", enrolled.originalAction?.branchName)

            val prepared = runBlocking {
                provisioner.prepareBranchWithEnrolledCompany(
                    SelfOwnedBranchFactsV1(fingerprint, "Main Branch", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                )
            }
            val pending = assertIs<LocalProvisionerPreparation.Prepared>(prepared).action
            assertEquals("Main Branch", pending.branchName)
        } finally {
            seam.closeWork(work)
        }
    }

    @Test
    fun businessPublicationRejectsCatalogBatchIdentityCollision() {
        val seam = foundedSeam()
        val work = seam.openWork()
        try {
            val gate = AndroidLocalCompanyIssuanceGate()
            val custody = SelfOwnedDesktopCompanyCustodyV2(seam.environment, seam.store, seam.keys, work, gate)
            val native = JcaBusinessPublicationCustody(seam.environment, work, gate, custody)
            val core = LocalCompanyBusinessPublicationCore(native) { error("unused") }
            val original = checkNotNull(custody.companyOriginal())
            val company = CompanyScope(original.original.organizationId, original.original.companyId)

            // Publish one real catalog batch through the production workflow.
            val batchId = id()
            val itemBytes = (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "{\"sku\":1}").encodeToByteArray()
            val proposal = CompanyCatalogBatchProposal(
                company,
                batchId,
                listOf(CompanyCatalogBatchItemProposal(id(), id(), itemBytes)),
            )
            val output = assertIs<AndroidOwnedResult.Value<CompanyCatalogBatchOutput>>(
                runBlocking {
                    work.run {
                        object : AndroidOwnedTask<CompanyCatalogBatchOutput> {
                            override fun execute() = core.publishCatalogBatch(proposal, "head.one", headSecret.toCharArray())
                            override fun discard(value: CompanyCatalogBatchOutput) = Unit
                            override fun clearInputs() = Unit
                        }
                    }
                },
            ).value
            assertEquals(batchId, output.batchId)

            // Attempt to retain a business publication reusing batchId -> must fail with CONFLICT!
            val content = (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "collide").encodeToByteArray()
            val colliding = NativeCompanyBusinessPublicationRecordV1(
                originalActionId = batchId,
                company = company,
                kind = CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                publicationId = id(),
                entityId = id(),
                keyId = id(),
                content = SelfOwnedOctetsV1(content),
                digest = sha256(content),
                phase = CompanyBusinessPublicationPhase.PREPARED,
            )
            val failure = assertFailsWith<SelfOwnedFailureV1> {
                custody.retainBusinessPublications(NativeCompanyBusinessPublicationStateV1(0L, listOf(colliding)))
            }
            assertEquals(SelfOwnedInstallationFailureV1.CONFLICT, failure.reason)
        } finally {
            seam.closeWork(work)
        }
    }

    @Test
    fun ed25519RejectsSmallOrderKeysOnJvm() {
        val zeroKey = ByteArray(32)
        val msg = "synthetic-offline-message".encodeToByteArray()
        val zeroSig = ByteArray(64)
        assertFalse(offlineInstallationVerifyEd25519(zeroKey, msg, zeroSig))
        // Order-1 / small-order identity point (0x01, 0x00, ...)
        val identityPoint = ByteArray(32).also { it[0] = 1 }
        assertFalse(offlineInstallationVerifyEd25519(identityPoint, msg, zeroSig))
    }

    @Test
    fun desktopSessionBootIdMatchesJvmUuidV8Exactly() {
        val installation = DomainId("00000000-0000-4000-8000-000000000301")
        val bootSession = "11111111-2222-4333-8444-555555555555"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("ukkera.desktop-boot-session/v2\u0000${installation.value}\u0000$bootSession".encodeToByteArray())
        digest[6] = ((digest[6].toInt() and 0x0f) or 0x80).toByte()
        digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toByte()
        val buffer = ByteBuffer.wrap(digest)
        val expected = DomainId(UUID(buffer.long, buffer.long).toString())
        assertEquals(expected, SelfOwnedBootMark.desktopSessionBootId(installation, bootSession))
    }
}
