package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class LocalEffectivePolicyCodecMemoizationSupportingTest {
    private val scope = BranchScope(
        DomainId("00000000-0000-4000-8000-000000000001"),
        DomainId("00000000-0000-4000-8000-000000000002"),
        DomainId("00000000-0000-4000-8000-000000000003"),
    )
    private val actorId = DomainId("00000000-0000-4000-8000-000000000004")

    private fun samplePolicy(revision: Long, grantLimit: Long? = 10_000L): ActivatedLocalPolicy = ActivatedLocalPolicy(
        scope = scope,
        actorId = actorId,
        revision = Revision(revision),
        grants = listOf(
            PermissionGrant(
                permission = Permission(SecurityAction.DISCOUNT, PermissionVerb.PERFORM),
                scope = scope,
                effect = GrantEffect.ALLOW,
                limits = PermissionLimits(maximumAmount = grantLimit?.let { Money(Currency.EGP, it) }),
                ownerAccess = OwnerAccess.OWN_ONLY,
            ),
        ),
        sessionPolicy = LocalSessionPolicy(),
        throttlePolicy = ThrottlePolicy(),
    )

    @Test
    fun memoizedDecodePreservesExactBindingAndFailsClosedOnAnyMutation() {
        val rev1 = samplePolicy(1L, 10_000L)
        val binding1 = ProtectedLocalBinding(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId), Revision(1L))
        val encoded1 = LocalEffectivePolicyCodec.encodePolicy(rev1)

        val first = LocalEffectivePolicyCodec.decodePolicy(binding1, encoded1)
        val second = LocalEffectivePolicyCodec.decodePolicy(binding1, encoded1)
        assertEquals(first.revision, second.revision)
        assertContentEquals(LocalEffectivePolicyCodec.encodePolicy(first), LocalEffectivePolicyCodec.encodePolicy(second))
        assertEquals(1, second.grants.size)
        assertEquals(first.grants.single().permission, second.grants.single().permission)
        assertEquals(first.grants.single().limits.maximumAmount, second.grants.single().limits.maximumAmount)

        // Any 1-bit mutation in plaintext must miss memoization and fail closed.
        val tampered = encoded1.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
        assertFailsWith<IllegalStateException> {
            LocalEffectivePolicyCodec.decodePolicy(binding1, tampered)
        }

        // Changing binding revision with old bytes must miss memoization and fail closed.
        val binding2 = ProtectedLocalBinding(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId), Revision(2L))
        assertFailsWith<IllegalStateException> {
            LocalEffectivePolicyCodec.decodePolicy(binding2, encoded1)
        }

        // Different valid policy at revision 2 decodes distinct result.
        val rev2 = samplePolicy(2L, 25_000L)
        val encoded2 = LocalEffectivePolicyCodec.encodePolicy(rev2)
        val decoded2 = LocalEffectivePolicyCodec.decodePolicy(binding2, encoded2)
        assertEquals(Revision(2L), decoded2.revision)
        assertFalse(LocalEffectivePolicyCodec.encodePolicy(first).contentEquals(LocalEffectivePolicyCodec.encodePolicy(decoded2)))
        assertEquals(Money(Currency.EGP, 25_000L), decoded2.grants.single().limits.maximumAmount)
    }
}
