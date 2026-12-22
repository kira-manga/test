package com.ukkera.pos.desktop

import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class DesktopColdStartBootstrapTest {
    @Test
    fun runsNativeProbingAndPeripheralInitOffCallerThreadAndStaysFailClosedWhenUnpackaged() = runBlocking {
        val callerThread = Thread.currentThread().name
        var observeThread: String? = null
        var peripheralThread: String? = null

        val result = loadDesktopBootstrap(
            dispatcher = Dispatchers.IO,
            observeComposition = {
                observeThread = Thread.currentThread().name
                null
            },
            createPeripherals = {
                peripheralThread = Thread.currentThread().name
                UnavailableLocalPeripheralHardware
            },
        )

        assertNotEquals(callerThread, observeThread, "DesktopClientComposition.observe() must execute off the UI/caller thread")
        assertNotEquals(callerThread, peripheralThread, "Peripheral gateway creation must execute off the UI/caller thread")
        assertNull(result.composition)
        assertEquals(PlatformFamily.DESKTOP, result.dependencies.platform.family)
        assertFalse(result.dependencies.branchGateway.configured)
        assertSame(UnavailableLocalPeripheralHardware, result.dependencies.peripherals)
    }

    @Test
    fun propagatesCancellationWithoutSwallowing() {
        assertFailsWith<CancellationException> {
            runBlocking {
                loadDesktopBootstrap(
                    dispatcher = Dispatchers.IO,
                    observeComposition = { throw CancellationException("cancelled cold start") },
                    createPeripherals = { error("must not run after cancellation") },
                )
            }
        }
    }
}
