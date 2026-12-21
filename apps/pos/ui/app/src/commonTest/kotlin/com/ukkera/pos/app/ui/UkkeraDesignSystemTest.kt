package com.ukkera.pos.app.ui

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UkkeraDesignSystemTest {

    @Test
    fun employeePolicyTargetSupportsHumanReadableLoginWithoutBreakingLegacyCallers() {
        val scope = BranchScope(
            organizationId = DomainId("11111111-1111-4111-8111-111111111111"),
            companyId = DomainId("22222222-2222-4222-8222-222222222222"),
            branchId = DomainId("33333333-3333-4333-8333-333333333333"),
        )
        val actorId = DomainId("44444444-4444-4444-8444-444444444444")
        val rev = Revision(2L)
        val legacy = LocalSetupEmployeePolicyTarget(scope = scope, actorId = actorId, expectedPolicyRevision = rev)
        assertNull(legacy.login)
        assertEquals(actorId, legacy.actorId)

        val withLogin = LocalSetupEmployeePolicyTarget(
            scope = scope,
            actorId = actorId,
            expectedPolicyRevision = rev,
            login = "sara.cashier",
        )
        assertEquals("sara.cashier", withLogin.login)
        assertEquals("LocalSetupEmployeePolicyTarget([REDACTED])", withLogin.toString())
    }
}
