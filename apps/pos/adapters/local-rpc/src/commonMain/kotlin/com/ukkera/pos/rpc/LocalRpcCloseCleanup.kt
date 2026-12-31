package com.ukkera.pos.rpc

import dev.p2pkit.rpc.RpcApplicationSession
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Shared fail-safe close orchestrator for [LocalRpcMasterSessionIngress.closeOwned].
 * Accumulates the first failure across every per-session revocation, child ingress close,
 * callback drain, binding retirement, and custody destruction step so a failure in an earlier
 * handle never leaks subsequent sessions, coroutines, or credential buffers.
 */
internal suspend fun closeOwnedSessionsAndChildren(
    deny: () -> Unit,
    ownsRegistration: Boolean,
    awaitSessionRevocation: suspend () -> Unit,
    snapshotActiveSessions: suspend () -> List<RpcApplicationSession>,
    revokeSession: suspend (RpcApplicationSession) -> Unit,
    stopCleanupJob: suspend () -> Unit,
    closeAuthentication: suspend () -> Unit,
    closePhysicalOriginal: suspend () -> Unit,
    closeSelfRegistration: (suspend () -> Unit)?,
    awaitCallbacksDrained: suspend () -> Unit,
    destroyCurrentIdentityCustody: suspend () -> Unit,
    retireBindingsAndClear: suspend () -> Unit,
    destroyBusinessCustody: suspend () -> Unit,
) = withContext(NonCancellable) {
    deny()
    var firstFailure: Throwable? = null
    fun recordFailure(failure: Throwable) {
        if (firstFailure == null) firstFailure = failure
    }
    try {
        // Denial alone cannot stop output whose authorization already returned true.
        // Await the exact SDK session cutoff before waiting for any owned callback.
        if (ownsRegistration) {
            try {
                awaitSessionRevocation()
            } catch (failure: Throwable) {
                recordFailure(failure)
            }
        } else {
            // Local denial prevents further entry publication. Every scope that could
            // already have escaped an authenticate callback is now in this exact list.
            // Candidates not published here are refused and revoked by their retained
            // callback before drain can complete; they cannot authorize an SDK output.
            val sessions = try {
                snapshotActiveSessions()
            } catch (failure: Throwable) {
                recordFailure(failure)
                emptyList()
            }
            for (session in sessions) {
                try {
                    revokeSession(session)
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
            }
        }
    } finally {
        try {
            stopCleanupJob()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        try {
            closeAuthentication()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        try {
            closePhysicalOriginal()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        try {
            closeSelfRegistration?.invoke()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        try {
            awaitCallbacksDrained()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        try {
            destroyCurrentIdentityCustody()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        try {
            retireBindingsAndClear()
        } catch (failure: Throwable) {
            recordFailure(failure)
        } finally {
            try {
                destroyBusinessCustody()
            } catch (failure: Throwable) {
                recordFailure(failure)
            }
        }
    }
    firstFailure?.let { throw it }
}

/**
 * Shared fail-safe close orchestrator for [LocalRpcMasterPhysicalOriginalIngress.closeOwned].
 * Accumulates errors across cleanup cancellation, pre-drain revocations, callback drain, and
 * post-drain revocations so no session revocation or drain step is skipped on partial failure.
 */
internal suspend fun closeOwnedPhysicalOriginal(
    deny: () -> Unit,
    cancelCleanupJob: suspend () -> Unit,
    snapshotSessions: suspend () -> List<RpcApplicationSession>,
    revokeSession: suspend (RpcApplicationSession) -> Unit,
    awaitCallbacksDrained: suspend () -> Unit,
    withFinalLocks: suspend (suspend () -> Unit) -> Unit,
    cleanupFailure: () -> Throwable?,
    clearEntriesOnCleanClose: suspend () -> Unit,
) = withContext(NonCancellable) {
    deny()
    var firstFailure: Throwable? = null
    fun recordFailure(failure: Throwable) {
        if (firstFailure == null) firstFailure = failure
    }
    try {
        try {
            cancelCleanupJob()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        // Retire every scope that could already have escaped before callback drain.
        val preDrainSessions = try {
            snapshotSessions()
        } catch (failure: Throwable) {
            recordFailure(failure)
            emptyList()
        }
        for (session in preDrainSessions) {
            try {
                revokeSession(session)
            } catch (failure: Throwable) {
                recordFailure(failure)
            }
        }
    } finally {
        try {
            awaitCallbacksDrained()
        } catch (failure: Throwable) {
            recordFailure(failure)
        }
        withFinalLocks {
            val remainingSessions = try {
                snapshotSessions()
            } catch (failure: Throwable) {
                recordFailure(failure)
                emptyList()
            }
            for (session in remainingSessions) {
                try {
                    revokeSession(session)
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
            }
            if (firstFailure == null && cleanupFailure() == null) {
                try {
                    clearEntriesOnCleanClose()
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
            }
        }
    }
    (firstFailure ?: cleanupFailure())?.let { throw it }
}
