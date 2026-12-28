package com.ukkera.pos.android

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import com.ukkera.pos.diagnostics.PosDiag

/** Minimal testable lock handle used by [AndroidMasterHostingWakeLockOwner]. */
internal interface MasterHostingLockHandle {
    val isHeld: Boolean
    fun acquire()
    fun release()
}

/**
 * Owns the scoped CPU `PARTIAL_WAKE_LOCK` + Wi-Fi low-latency/high-perf lock while the Android
 * foreground Master hosting service is active, preventing Doze/Wi-Fi sleep from stalling P2pKit
 * PING/PONG heartbeats and dropping LAN Clients after 30 s.
 *
 * Strictly idempotent on both [acquire] and [release] and guaranteed not to throw on service
 * teardown or OEM power-manager quirks.
 */
internal class AndroidMasterHostingWakeLockOwner(
    private val createCpuLock: () -> MasterHostingLockHandle?,
    private val createWifiLock: () -> MasterHostingLockHandle?,
) {
    private val gate = Any()
    private var cpuLock: MasterHostingLockHandle? = null
    private var wifiLock: MasterHostingLockHandle? = null
    private var active = false

    val isActive: Boolean
        get() = synchronized(gate) { active }

    fun acquire() {
        var cpuHeld = false
        var wifiHeld = false
        synchronized(gate) {
            if (active) return
            val cpu = runCatching {
                createCpuLock()?.also { handle ->
                    if (!handle.isHeld) handle.acquire()
                }
            }.onFailure {
                PosDiag.warn("android.service.wakelock", "cpu_wakelock_acquire_failed", error = it)
            }.getOrNull()
            val wifi = runCatching {
                createWifiLock()?.also { handle ->
                    if (!handle.isHeld) handle.acquire()
                }
            }.onFailure {
                PosDiag.warn("android.service.wakelock", "wifi_lock_acquire_failed", error = it)
            }.getOrNull()
            cpuLock = cpu
            wifiLock = wifi
            cpuHeld = cpu?.isHeld == true
            wifiHeld = wifi?.isHeld == true
            active = cpuHeld || wifiHeld
        }
        PosDiag.info(
            component = "android.service.wakelock",
            event = "hosting_locks_acquired",
            fields = mapOf("cpuHeld" to cpuHeld.toString(), "wifiHeld" to wifiHeld.toString()),
        )
    }

    fun release() {
        var releasedCpu = false
        var releasedWifi = false
        synchronized(gate) {
            val cpu = cpuLock
            val wifi = wifiLock
            cpuLock = null
            wifiLock = null
            active = false
            if (cpu != null) {
                runCatching {
                    if (cpu.isHeld) {
                        cpu.release()
                        releasedCpu = true
                    }
                }.onFailure {
                    PosDiag.warn("android.service.wakelock", "cpu_wakelock_release_failed", error = it)
                }
            }
            if (wifi != null) {
                runCatching {
                    if (wifi.isHeld) {
                        wifi.release()
                        releasedWifi = true
                    }
                }.onFailure {
                    PosDiag.warn("android.service.wakelock", "wifi_lock_release_failed", error = it)
                }
            }
        }
        if (releasedCpu || releasedWifi) {
            PosDiag.info(
                component = "android.service.wakelock",
                event = "hosting_locks_released",
                fields = mapOf("cpuReleased" to releasedCpu.toString(), "wifiReleased" to releasedWifi.toString()),
            )
        }
    }

    companion object {
        private const val CPU_LOCK_TAG = "ukkera.pos:LocalMasterHost"
        private const val WIFI_LOCK_TAG = "ukkera.pos:LocalMasterWifi"

        fun forContext(context: Context): AndroidMasterHostingWakeLockOwner {
            val appContext = context.applicationContext
            return AndroidMasterHostingWakeLockOwner(
                createCpuLock = {
                    val power = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val lock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, CPU_LOCK_TAG)?.apply {
                        setReferenceCounted(false)
                    }
                    lock?.let {
                        object : MasterHostingLockHandle {
                            override val isHeld: Boolean get() = it.isHeld
                            override fun acquire() { it.acquire() }
                            override fun release() { it.release() }
                        }
                    }
                },
                createWifiLock = {
                    val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    @Suppress("DEPRECATION")
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    @Suppress("DEPRECATION")
                    val lock = wifi?.createWifiLock(mode, WIFI_LOCK_TAG)?.apply {
                        setReferenceCounted(false)
                    }
                    lock?.let {
                        object : MasterHostingLockHandle {
                            override val isHeld: Boolean get() = it.isHeld
                            override fun acquire() { it.acquire() }
                            override fun release() { it.release() }
                        }
                    }
                },
            )
        }
    }
}
