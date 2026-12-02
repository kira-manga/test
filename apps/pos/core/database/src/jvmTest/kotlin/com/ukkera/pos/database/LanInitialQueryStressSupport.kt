package com.ukkera.pos.database

import com.ukkera.pos.app.*

/** Self-authored, NOT independent. QRS v1.0.2: three explicit concurrent UI
 * refresh/first-read schedules through the actual native/Room/SDK compositions.
 * No backend, permission, peer, credential result or currentness is substituted. */
internal object LanInitialQueryStressSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.firstQueryStressSupporting"
    const val MAPPING_VERSION = "first-ui-query-refresh-stress-supporting-v1.0.2"
    fun enabled(): Boolean = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)

    /** Read code provenance only, before the first native ceremony. No service/authority hook. */
    fun observeClassProvenance() {
        for (name in listOf("com.ukkera.pos.database.LocalMasterRpcSessionFence",
            "com.ukkera.pos.database.LocalMasterRpcPeerRegistry", "com.ukkera.pos.rpc.LocalRpcMasterSessionIngress")) {
            val type = Class.forName(name, false, LanInitialQueryStressSupport::class.java.classLoader)
            val bytes = checkNotNull(type.getResourceAsStream("/" + name.replace('.', '/') + ".class")).use { it.readBytes() }
            println("QRS loaded code: class=$name; source=${type.protectionDomain.codeSource.location}; sha256=${com.ukkera.pos.security.sha256(bytes).value}")
        }
    }

    suspend fun runClient(role: String, exchange: LanFixtureExchange, initial: BranchUiSession,
        signIn: suspend () -> BranchUiSession): BranchUiSession {
        var session = initial
        repeat(3) { round ->
            val key = "first-query.round${round + 1}"
            if (role == "client1") {
                exchange.await("$key.client2-ready")
                if (round == 0 && LanInitialQueryWriteProbe.enabled())
                    exchange.putText("first-query.probe.armed", "first-genuine-Client2-business-read-window")
                exchange.putText("$key.begin", "refresh-and-first-protected-read")
                if (round == 0 && LanInitialQueryWriteProbe.enabled())
                    exchange.await("first-query.probe.mutation-finished")
                val current = session.current()
                check(current is LocalSessionCheckResult.Current && current.attachmentKey != null)
                val before = checkNotNull(current.attachmentKey)
                exchange.putText("$key.client1-current", "actual-protected-current-before-the-one-refresh")
                val result = session.refresh()
                check(result is LocalSessionCheckResult.Current && result.attachmentKey != before && session.isCurrent()) {
                    "QRS round ${round + 1} actual Client1 UI refresh unavailable"
                }
                exchange.putText("$key.client1-refreshed", "actual-current-fresh-attachment")
                exchange.await("$key.client2-read")
            } else {
                check(role == "client2")
                if (round == 0 && LanInitialQueryWriteProbe.enabled())
                    exchange.await("first-query.probe.master-ready")
                if (round > 0) {
                    check(session.logout() == LocalSessionEndResult.REVOKED)
                    session = signIn()
                    check(session.isCurrent() && session.current() is LocalSessionCheckResult.Current)
                }
                exchange.putText("$key.client2-ready", "actual-fresh-ui-session-before-first-business-read")
                exchange.await("$key.begin")
                val result = session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
                check(result is LocalReadResult.Available) {
                    "QRS round ${round + 1} actual Client2 first UI read unavailable: ${(result as? LocalReadResult.Unavailable)?.problem}"
                }
                exchange.putText("$key.client2-read", "actual-protected-first-cash-page-available")
                exchange.await("$key.client1-refreshed")
            }
        }
        return session
    }

    fun verifyAfterClosed(exchange: LanFixtureExchange) {
        if (LanInitialQueryWriteProbe.enabled()) {
            for (label in listOf("window", "mutation-finished", "resumed"))
                check(exchange.read("first-query.probe.$label") != null)
            check(exchange.read("first-query.probe.timeout") == null)
        }
        repeat(3) { round ->
            for (suffix in listOf("client2-ready", "begin", "client1-current", "client1-refreshed", "client2-read"))
                check(exchange.read("first-query.round${round + 1}.$suffix") != null)
        }
        exchange.putText("first-query.stress.verified", "three-real-ui-refresh-first-query-schedules-and-original-complete-renewal-case")
    }
}
