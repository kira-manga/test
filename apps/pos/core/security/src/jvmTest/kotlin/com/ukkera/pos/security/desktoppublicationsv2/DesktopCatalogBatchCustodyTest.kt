package com.ukkera.pos.security.desktoppublicationsv2

import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopseamv2.DesktopSeamV2Double
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Self-authored supporting tests for additive head-approved catalog batch custody (#198).
 * Verifies single-ceremony signing, P-256 original root endorsement, exact digest binding,
 * tamper refusal, and cold-reopen persistence while keeping V1 256-publication bounds untouched.
 */
class DesktopCatalogBatchCustodyTest {
    private val secret = "synthetic-head-pass-2026"
    private var sequence = 90_000
    private fun id() = DomainId("00000000-0000-4000-8000-%012x".format(sequence++))

    private fun founded(): DesktopSeamV2Double = DesktopSeamV2Double().also { seam ->
        val work = seam.openWork()
        try {
            val core = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, seam.keys, work)
            val facts = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1("Synthetic Batch Catalog", "Synthetic Person", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                "Synthetic Head", "head.one", LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE, LocalCompanyHeadPurposeV1.entries.toSet(),
            )
            core.completeNewCompanyAndHead(
                core.prepareNewCompanyAndHead(facts),
                "synthetic-installer-pass".toCharArray(),
                secret.toCharArray(),
            )
        } finally {
            seam.closeWork(work)
        }
    }

    private fun <T> session(seam: DesktopSeamV2Double, block: (LocalCompanyBusinessPublicationCore, SelfOwnedDesktopCompanyCustodyV2) -> T): T {
        val work = seam.openWork()
        val gate = AndroidLocalCompanyIssuanceGate()
        val custody = SelfOwnedDesktopCompanyCustodyV2(seam.environment, seam.store, seam.keys, work, gate)
        val native = JcaBusinessPublicationCustody(seam.environment, work, gate, custody)
        val core = LocalCompanyBusinessPublicationCore(native) { error("Nonserial checks must not fabricate native history") }
        return try {
            block(core, custody)
        } finally {
            seam.closeWork(work)
        }
    }

    private fun <T> runOwned(seam: DesktopSeamV2Double, block: (LocalCompanyBusinessPublicationCore, SelfOwnedDesktopCompanyCustodyV2) -> T): AndroidOwnedResult<T> {
        val work = seam.openWork()
        val gate = AndroidLocalCompanyIssuanceGate()
        val custody = SelfOwnedDesktopCompanyCustodyV2(seam.environment, seam.store, seam.keys, work, gate)
        val native = JcaBusinessPublicationCustody(seam.environment, work, gate, custody)
        val core = LocalCompanyBusinessPublicationCore(native) { error("Nonserial checks must not fabricate native history") }
        return try {
            runBlocking {
                work.run {
                    object : AndroidOwnedTask<T> {
                        override fun execute() = block(core, custody)
                        override fun discard(value: T) = Unit
                        override fun clearInputs() = Unit
                    }
                }
            }
        } finally {
            seam.closeWork(work)
        }
    }

    @Test
    fun catalogBatchPublishesExceeding256ItemsVerifiesExactDigestsAndSurvivesColdReopen() {
        val seam = founded()
        val count = 600 // Exceeds V1 256 limit while keeping V1 ledger completely untouched.
        val payloads = (1..count).map { idx ->
            (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "{\"syntheticSku\":$idx}").encodeToByteArray()
        }
        val (company, output) = assertIs<AndroidOwnedResult.Value<Pair<CompanyScope, CompanyCatalogBatchOutput>>>(
            runOwned(seam) { core, custody ->
                val original = checkNotNull(custody.companyOriginal())
                val scope = CompanyScope(original.original.organizationId, original.original.companyId)
                val items = payloads.map { CompanyCatalogBatchItemProposal(id(), id(), it) }
                val proposal = CompanyCatalogBatchProposal(scope, id(), items)
                scope to core.publishCatalogBatch(proposal, "head.one", secret.toCharArray())
            },
        ).value

        assertEquals(count, output.itemSignatures.size)
        assertNotNull(seam.catalogBatchBytes)
        assertNull(seam.businessPublicationBytes) // V1 ledger untouched

        // Reopen in a fresh native lifetime and verify every signature + reject tampered/uncommitted content.
        assertIs<AndroidOwnedResult.Value<Unit>>(
            runOwned(seam) { core, _ ->
                val trust = core.readTrust()
                assertTrue(trust.isCatalogBatchKey(company, output.signingKeyId))
                for (i in 0 until count) {
                    val sig = output.itemSignatures[i]
                    assertTrue(trust.verify(company, sig.signingKeyId, payloads[i], sig.signatureHex))
                }
                val tampered = payloads[0].copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
                assertFalse(trust.verify(company, output.signingKeyId, tampered, output.itemSignatures[0].signatureHex))
                val wrongDomain = (CompanyBusinessPublicationKind.PRICE_POLICY_V1.domain + "{\"syntheticSku\":1}").encodeToByteArray()
                assertFalse(trust.verify(company, output.signingKeyId, wrongDomain, output.itemSignatures[0].signatureHex))
                val foreignCompany = CompanyScope(company.organizationId, id())
                assertFalse(trust.verify(foreignCompany, output.signingKeyId, payloads[0], output.itemSignatures[0].signatureHex))
            },
        )
    }

    @Test
    fun wrongHeadPasswordAndTamperedBatchEnvelopeFailClosed() {
        val seam = founded()
        val payload = (CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain + "{\"syntheticSku\":1}").encodeToByteArray()

        // Wrong head password refuses without creating a ledger.
        val refused = assertIs<AndroidOwnedResult.Unavailable>(
            runOwned(seam) { core, custody ->
                val original = checkNotNull(custody.companyOriginal())
                val scope = CompanyScope(original.original.organizationId, original.original.companyId)
                val proposal = CompanyCatalogBatchProposal(scope, id(), listOf(CompanyCatalogBatchItemProposal(id(), id(), payload)))
                core.publishCatalogBatch(proposal, "head.one", "wrong-synthetic-pass".toCharArray())
            },
        )
        assertEquals(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED, refused.reason)
        assertNull(seam.catalogBatchBytes)

        // Advance past durable head throttle cooldown before retrying with valid password.
        seam.elapsed.addAndGet(120_000L)

        // Valid batch publish succeeds.
        assertIs<AndroidOwnedResult.Value<CompanyCatalogBatchOutput>>(
            runOwned(seam) { core, custody ->
                val original = checkNotNull(custody.companyOriginal())
                val scope = CompanyScope(original.original.organizationId, original.original.companyId)
                val proposal = CompanyCatalogBatchProposal(scope, id(), listOf(CompanyCatalogBatchItemProposal(id(), id(), payload)))
                core.publishCatalogBatch(proposal, "head.one", secret.toCharArray())
            },
        )
        val genuine = checkNotNull(seam.catalogBatchBytes).copyOf()

        // Flip 1 byte in the sealed ledger envelope -> STATE_UNCERTAIN.
        seam.catalogBatchBytes = genuine.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        val tampered = assertIs<AndroidOwnedResult.Unavailable>(runOwned(seam) { core, _ -> core.readTrust() })
        assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, tampered.reason)

        // Restore genuine bytes -> reads cleanly.
        seam.catalogBatchBytes = genuine
        assertIs<AndroidOwnedResult.Value<NativeCompanyPublicationTrust>>(runOwned(seam) { core, _ -> core.readTrust() })
    }
}
