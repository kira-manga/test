package com.ukkera.pos.database

import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import java.io.OutputStream
import java.io.PrintStream
import java.util.concurrent.atomic.AtomicBoolean

/** Self-authored, NOT independent. Timing fault only: actual native/SDK callback
 * and real authorized metadata mutation. Supplies no native identity or verdict. */
internal object LanInitialQueryWriteProbe {
    const val ENABLE_PROPERTY = "ukkera.lan.firstQueryWriteProbe"
    fun enabled(): Boolean = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)

    suspend fun runMaster(master: LanGenuineProcessEndpoint.LanGenuineMaster, exchange: LanFixtureExchange) {
        master.withOwner { endpoint, credentials ->
            exchange.putText("first-query.probe.master-ready", "actual-owner-current-cash-configure-permission")
            exchange.await("first-query.probe.window")
            val drawer = DomainId.random()
            exchange.putText("first-query.probe.drawer", drawer.value)
            master.cash(endpoint, credentials, LocalCashRequestV1.ConfigureDrawer(drawer,
                "Synthetic first-query metadata", Currency.EGP))
        } // Includes actual protected owner logout, no Client account/device/policy change.
        exchange.putText("first-query.probe.mutation-finished", "real-protected-metadata-commit-and-owner-logout-settled")
    }

    fun install(exchange: LanFixtureExchange): AutoCloseable {
        val original = System.err
        val selected = AtomicBoolean(false)
        val wrapper = object : PrintStream(OutputStream.nullOutputStream(), true) {
            // Delegate before pausing, without retaining the downstream PrintStream lock.
            override fun println(message: String?) { original.println(message); observe(message.orEmpty()) }
            override fun println(value: Any?) { original.println(value); observe(value?.toString().orEmpty()) }
            override fun write(bytes: ByteArray, offset: Int, length: Int) { original.write(bytes, offset, length) }
            override fun write(value: Int) { original.write(value) }
            override fun flush() { original.flush() }
            override fun close() { flush() }

            private fun observe(message: String) {
                if (!message.contains("LAN RPC read timing:") || !message.contains("phase=AUTHENTICATE;") ||
                    !message.contains("stage=ORIGINAL_BINDING;") || !message.contains("final=false") ||
                    exchange.read("first-query.probe.armed") == null || selected.get()) return
                val actualChangesCallback = Thread.currentThread().stackTrace.any {
                    it.className == "com.ukkera.pos.rpc.LocalRpcMasterSessionIngress" &&
                        it.methodName.startsWith("authenticateChangesOwned")
                }
                if (!actualChangesCallback || !selected.compareAndSet(false, true)) return
                exchange.putText("first-query.probe.window", "actual-changes-authentication-after-native-binding-before-retention")
                val began = System.nanoTime()
                while (exchange.read("first-query.probe.mutation-finished") == null) {
                    if (System.nanoTime() - began >= 3_000_000_000L) {
                        exchange.putText("first-query.probe.timeout", "timing-probe-failed-no-authority-or-result-substitute")
                        return
                    }
                    Thread.sleep(2)
                }
                exchange.putText("first-query.probe.resumed", "actual-unrelated-master-writes-settled-before-retention")
            }
        }
        System.setErr(wrapper)
        return AutoCloseable { System.setErr(original); wrapper.flush() }
    }
}
