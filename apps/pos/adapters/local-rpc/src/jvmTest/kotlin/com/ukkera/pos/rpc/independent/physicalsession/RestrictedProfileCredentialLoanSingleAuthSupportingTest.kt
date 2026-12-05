package com.ukkera.pos.rpc.independent.physicalsession

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Self-authored supporting verification for #424:
 * Confirms that `LocalRpcIdentityBinding.retainedCredentialsForProtectedOriginalCheck`
 * performs ZERO pre-queue `PrincipalVerifier.verifyLocal` calls (unlike
 * `currentOriginalCredentials`, which triggers an extra pre-queue authentication before
 * the protected endpoint's own post-queue check).
 */
class RestrictedProfileCredentialLoanSingleAuthSupportingTest {
    @Test
    fun retainedCredentialLoanPerformsZeroPreQueuePrincipalAuthentications() = runTest {
        physicalSessionFixture { f ->
            val binding = assertNotNull(f.bind())
            val scope = assertNotNull(f.scope(binding))
            val context = f.authorizationData(scope)

            val callsBeforeLoan = f.verifier.observations.size
            val loan = assertNotNull(binding.retainedCredentialsForProtectedOriginalCheck(context))
            try {
                assertEquals(
                    callsBeforeLoan,
                    f.verifier.observations.size,
                    "retainedCredentialsForProtectedOriginalCheck must not call PrincipalVerifier before endpoint queue wait",
                )
            } finally {
                loan.bearer.destroy()
            }

            // Contrast: currentOriginalCredentials triggers a pre-queue verifyLocal call.
            val callsBeforeCurrent = f.verifier.observations.size
            val current = assertNotNull(binding.currentOriginalCredentials(context))
            try {
                assertEquals(
                    callsBeforeCurrent + 1,
                    f.verifier.observations.size,
                    "currentOriginalCredentials is the pre-queue verification path that caused double auth",
                )
            } finally {
                current.bearer.destroy()
            }
            f.callerA.assertIntact()
        }
    }
}
