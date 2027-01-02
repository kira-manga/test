package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalLanPairingCourierView
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.computePairingMatchCodeV1
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns LAN pairing discovery (UDP broadcaster/scanner), tracked manual IP:port probing,
 * LAN pairing courier HTTP server/state, 15-minute session expiry, and courier view projection
 * for [LocalSetupCoordinator].
 */
internal class SetupLanPairingCoordinator(
    private val gate: LocalSetupMonitor,
    private val scope: CoroutineScope,
    private val isRetiringLocked: () -> Boolean,
    private val currentViewLocked: () -> LocalSetupView,
    private val activeMasterScopeLocked: () -> BranchScope?,
    private val activeLanHostPortLocked: () -> Int,
    private val readBranchProfileDirect: () -> LocalMasterQuickBranchProfile?,
    private val publishLocked: () -> Unit,
    private val isTrainingComposition: () -> Boolean = { false },
    private val operatingModeLocked: () -> LocalBranchOperatingMode = { LocalBranchOperatingMode.TEAM },
) {
    private var lanPairingServer: LanPairingServerHandle? = null
    private var lanPairingState: LanPairingCourierState? = null
    private var lanPairingInvite: LocalLanPairingInviteV1? = null
    private var lanPairingExpiryJob: Job? = null
    private var lanPairingStatus: LocalText? = null
    private var lanPairingStatusCaution: Boolean = false
    private var courierStartGeneration: Long = 0L
    private data class DiscoveredLanBeaconEntry(
        val beacon: LocalLanPairingBeaconV1,
        val lastSeen: TimeMark,
    )

    private var lanDiscoveryBroadcaster: LanDiscoveryHandle? = null
    private var lanDiscoveryScanner: LanDiscoveryHandle? = null
    private var lanDiscoveryPruneJob: Job? = null
    private val discoveredLanBeacons = LinkedHashMap<String, DiscoveredLanBeaconEntry>()
    private var manualProbeStatus: LocalText? = null
    private var manualProbeJob: Job? = null

    private fun pruneStaleBeaconsLocked(): Boolean {
        val iterator = discoveredLanBeacons.entries.iterator()
        var removed = false
        while (iterator.hasNext()) {
            if (iterator.next().value.lastSeen.elapsedNow() > LAN_BEACON_TTL) {
                iterator.remove()
                removed = true
            }
        }
        return removed
    }

    private fun recordDiscoveredBeaconLocked(beacon: LocalLanPairingBeaconV1): Boolean {
        val pruned = pruneStaleBeaconsLocked()
        val now = TimeSource.Monotonic.markNow()
        val existing = discoveredLanBeacons.remove(beacon.key)
        while (discoveredLanBeacons.size >= MAX_DISCOVERED_LAN_BEACONS) {
            val oldestKey = discoveredLanBeacons.keys.firstOrNull() ?: break
            discoveredLanBeacons.remove(oldestKey)
        }
        discoveredLanBeacons[beacon.key] = DiscoveredLanBeaconEntry(beacon, now)
        return pruned || existing?.beacon != beacon
    }

    fun currentCourierStateLocked(): LanPairingCourierState? = lanPairingState

    fun currentInviteLocked(): LocalLanPairingInviteV1? = lanPairingInvite

    fun setPairingStatusLocked(status: LocalText?, caution: Boolean) {
        lanPairingStatus = status
        lanPairingStatusCaution = caution
    }

    fun setPairingStatusAndPublishLocked(status: LocalText, caution: Boolean) {
        lanPairingStatus = status
        lanPairingStatusCaution = caution
        publishLocked()
    }

    fun updatePendingPairingStatusIfChangedLocked(pendingMsg: LocalText) {
        if (lanPairingStatus != pendingMsg || lanPairingStatusCaution) {
            lanPairingStatus = pendingMsg
            lanPairingStatusCaution = false
            publishLocked()
        }
    }

    fun isDiscoveryActiveLocked(): Boolean {
        val view = currentViewLocked()
        return !isRetiringLocked() && !view.locked && lanDiscoveryScanner != null
    }

    fun discoveredBeaconsLocked(): List<LocalLanPairingBeaconV1> {
        val view = currentViewLocked()
        if (isRetiringLocked() || view.locked) return emptyList()
        pruneStaleBeaconsLocked()
        return discoveredLanBeacons.values.map { it.beacon }
    }

    fun manualProbeStatusLocked(): LocalText? {
        val view = currentViewLocked()
        return if (isRetiringLocked() || view.locked) null else manualProbeStatus
    }

    fun startLanPairingDiscovery() {
        withSetupLock(gate) {
            val view = currentViewLocked()
            if (isRetiringLocked() || view.locked) return@withSetupLock
            if (isTrainingComposition()) {
                PosDiag.warn("setup.lan_pairing", "discovery_blocked_training_mode")
                lanPairingStatus = LocalText(
                    "LAN pairing discovery and UDP broadcast are disabled in Training mode.",
                    "تم تعطيل اكتشاف الاقتران والبث عبر الشبكة المحلية في وضع التدريب.",
                )
                lanPairingStatusCaution = true
                publishLocked()
                return@withSetupLock
            }
            if (lanDiscoveryScanner != null) return@withSetupLock
            manualProbeStatus = null
            lanDiscoveryScanner = startLanDiscoveryScanner(scope) { beacon ->
                withSetupLock(gate) {
                    if (!isRetiringLocked() && lanDiscoveryScanner != null) {
                        if (recordDiscoveredBeaconLocked(beacon)) {
                            publishLocked()
                        }
                    }
                }
            }
            lanDiscoveryPruneJob?.cancel()
            lanDiscoveryPruneJob = scope.launch {
                while (isActive) {
                    delay(2_000L)
                    withSetupLock(gate) {
                        if (isRetiringLocked() || lanDiscoveryScanner == null) return@withSetupLock
                        if (pruneStaleBeaconsLocked()) {
                            publishLocked()
                        }
                    }
                }
            }
            publishLocked()
        }
    }

    fun stopLanPairingDiscovery() {
        withSetupLock(gate) {
            lanDiscoveryPruneJob?.cancel()
            lanDiscoveryPruneJob = null
            runCatching { lanDiscoveryScanner?.close() }
            lanDiscoveryScanner = null
            discoveredLanBeacons.clear()
            publishLocked()
        }
    }

    fun probeManualLanMaster(hostAddress: String, port: Int) {
        val trimmed = hostAddress.trim()
        if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(trimmed) || port !in 1..65535) {
            withSetupLock(gate) {
                if (isRetiringLocked()) return@withSetupLock
                manualProbeStatus = LocalText(
                    "Enter a valid local IP address (e.g. 192.168.1.10) and port.",
                    "أدخل عنوان IP محليًا صالحًا (مثل 192.168.1.10) ورقم منفذ.",
                )
                publishLocked()
            }
            return
        }
        val launched: Job? = withSetupLock(gate) {
            if (isRetiringLocked()) return@withSetupLock null
            manualProbeJob?.cancel()
            manualProbeStatus = LocalText(
                "Checking $trimmed:$port...",
                "جارٍ التحقق من \u2066$trimmed:$port\u2069...",
            )
            publishLocked()
            scope.launch(start = CoroutineStart.LAZY) {
                val result = probeLanPairingEndpointInfo(trimmed, port)
                withSetupLock(gate) {
                    if (isRetiringLocked() || manualProbeJob !== coroutineContext[Job]) return@withSetupLock
                    manualProbeJob = null
                    when (result) {
                        is LanPairingClientResult.Ok -> {
                            val beacon = LocalLanPairingBeaconV1.decodeWire(result.bytes)
                            if (beacon != null) {
                                recordDiscoveredBeaconLocked(beacon)
                                manualProbeStatus = LocalText(
                                    "Found ${beacon.branchName}. Select it above to connect.",
                                    "تم العثور على ${beacon.branchName}. اختره أعلاه للاتصال.",
                                )
                            } else {
                                manualProbeStatus = LocalText(
                                    "A service responded, but it is not a Ukkera POS Master.",
                                    "استجابت خدمة لكنها ليست الجهاز الرئيسي لـ Ukkera POS.",
                                )
                            }
                        }
                        is LanPairingClientResult.Pending -> {
                            manualProbeStatus = LocalText(
                                "Master is not accepting new devices yet. Open Pair New Device on Master first.",
                                "الجهاز الرئيسي لا يقبل أجهزة جديدة بعد. افتح إقران جهاز جديد على الرئيسي أولًا.",
                            )
                        }
                        is LanPairingClientResult.Failed -> {
                            manualProbeStatus = LocalText(
                                "Could not reach Master at $trimmed:$port. Check Wi-Fi and firewall.",
                                "تعذر الوصول إلى الرئيسي على \u2066$trimmed:$port\u2069. تحقق من الواي فاي وجدار الحماية.",
                            )
                        }
                    }
                    publishLocked()
                }
            }.also { manualProbeJob = it }
        }
        launched?.start()
    }

    fun selectDiscoveredLanMaster(beacon: LocalLanPairingBeaconV1) {
        withSetupLock(gate) {
            val view = currentViewLocked()
            if (isRetiringLocked() || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.FRESH_TARGET
            ) return@withSetupLock
            lanDiscoveryPruneJob?.cancel()
            lanDiscoveryPruneJob = null
            runCatching { lanDiscoveryScanner?.close() }
            lanDiscoveryScanner = null
            discoveredLanBeacons.clear()
            lanPairingInvite = beacon.toCourierInvite()
            lanPairingStatus = LocalText(
                "Connecting to ${beacon.branchName}...",
                "جارٍ الاتصال بفرع ${beacon.branchName}...",
            )
            lanPairingStatusCaution = false
            publishLocked()
        }
    }

    fun startLanPairingCourier(bindAddress: String) {
        data class StartRequest(
            val trimmed: String,
            val masterScope: BranchScope,
            val masterRpcPort: Int,
            val fallbackBranchName: String?,
            val companyName: String?,
            val fingerprintShort: String,
            val trainingMode: Boolean,
            val token: String,
            val generation: Long,
        )

        val request = withSetupLock(gate) {
            val view = currentViewLocked()
            if (isRetiringLocked() || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER
            ) return@withSetupLock null
            if (operatingModeLocked() == LocalBranchOperatingMode.SOLO) {
                PosDiag.info("setup.lan_pairing", "courier_refused_solo_mode")
                lanPairingStatus = LocalText(
                    "This store is currently in Solo Mode (single device). Switch to Team / Multi-Device Mode in Settings → Store Mode before pairing devices.",
                    "هذا المتجر يعمل حاليًا في الوضع الفردي (جهاز واحد). بدّل إلى وضع الفريق / متعدد الأجهزة من الإعدادات ← وضع المتجر قبل إقران الأجهزة.",
                )
                lanPairingStatusCaution = true
                publishLocked()
                return@withSetupLock null
            }
            val masterScope = activeMasterScopeLocked() ?: return@withSetupLock null
            val trimmed = bindAddress.trim()
            if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(trimmed)) {
                lanPairingStatus = LocalText(
                    "Select or enter a private LAN IPv4 address (e.g. 192.168.x.x or 10.x.x.x) to host LAN pairing.",
                    "اختر أو أدخل عنوان IPv4 خاص بالشبكة المحلية (مثل 192.168.x.x أو 10.x.x.x) لاستضافة الاقتران عبر الشبكة المحلية.",
                )
                lanPairingStatusCaution = true
                publishLocked()
                return@withSetupLock null
            }
            stopLanPairingCourierLocked()
            val generation = ++courierStartGeneration
            StartRequest(
                trimmed = trimmed,
                masterScope = masterScope,
                masterRpcPort = activeLanHostPortLocked(),
                fallbackBranchName = view.native?.branchName,
                companyName = view.company?.companyName,
                fingerprintShort = view.native?.targetFingerprint?.take(12).orEmpty(),
                trainingMode = isTrainingComposition(),
                token = DomainId.random().value.replace("-", "").lowercase(),
                generation = generation,
            )
        } ?: return

        val courierState = LanPairingCourierState(request.token) {
            withSetupLock(gate) { publishLocked() }
        }
        var startedHandle: LanPairingServerHandle? = null
        var startedBroadcaster: LanDiscoveryHandle? = null
        try {
            // Perform disk/Keychain profile reads and TCP/UDP socket binding strictly outside gate
            // so watchdog ticks, UI locking, and coordinator operations are never stalled.
            val profile = runCatching { readBranchProfileDirect() }
                .onFailure { failure ->
                    if (failure is CancellationException) throw failure
                    PosDiag.warn("setup.lan_pairing", "branch_profile_read_failed", error = failure)
                }
                .getOrNull()
            val handle = startLanPairingServer(request.trimmed, courierState, scope)
            startedHandle = handle
            val invite = LocalLanPairingInviteV1(
                scope = request.masterScope,
                hostAddress = handle.boundAddress,
                hostPort = handle.boundPort,
                pairingToken = request.token,
                masterRpcPort = request.masterRpcPort,
            )
            val beacon = LocalLanPairingBeaconV1(
                branchName = profile?.branchName?.ifBlank { null } ?: request.fallbackBranchName ?: "Main Branch",
                companyName = request.companyName ?: profile?.branchName ?: "Ukkera POS",
                businessType = profile?.businessType ?: LocalBusinessType.RETAIL,
                scope = invite.scope,
                hostAddress = handle.boundAddress,
                pairingPort = handle.boundPort,
                sessionTag = request.token,
                masterFingerprintShort = request.fingerprintShort,
                masterRpcPort = request.masterRpcPort,
            )
            courierState.setPublicBeacon(beacon)
            // Never broadcast UDP 47471 discovery beacons from isolated Training compositions (#858),
            // while still allowing explicit QR/invite HTTP pairing for isolated multi-device staging/tests.
            startedBroadcaster = if (request.trainingMode) {
                PosDiag.info("setup.lan_pairing", "udp_broadcast_suppressed_training_mode")
                null
            } else {
                startLanDiscoveryBroadcaster(beacon, scope)
            }
            val committed = withSetupLock(gate) {
                val view = currentViewLocked()
                val stillValid = !isRetiringLocked() && !view.locked &&
                    view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING &&
                    view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER &&
                    courierStartGeneration == request.generation
                if (!stillValid) return@withSetupLock false
                lanDiscoveryBroadcaster = startedBroadcaster
                lanPairingServer = handle
                lanPairingState = courierState
                lanPairingInvite = invite
                lanPairingExpiryJob = scope.launch {
                    delay(LAN_PAIRING_SESSION_TTL)
                    withSetupLock(gate) {
                        if (lanPairingState === courierState) {
                            stopLanPairingCourierLocked()
                            lanPairingStatus = LocalText(
                                "Pairing session expired after 15 minutes. Start a new session to pair another device.",
                                "انتهت مهلة جلسة الاقتران بعد 15 دقيقة. ابدأ جلسة جديدة لاقتران جهاز آخر.",
                            )
                            lanPairingStatusCaution = false
                            publishLocked()
                        }
                    }
                }
                lanPairingStatus = LocalText(
                    "Master is visible on local Wi-Fi / LAN. Open Register Device on the new device to pair.",
                    "الجهاز الرئيسي ظاهر على الشبكة المحلية. افتح تسجيل جهاز على الجهاز الجديد للاقتران.",
                )
                lanPairingStatusCaution = false
                publishLocked()
                true
            }
            if (!committed) {
                runCatching { startedBroadcaster?.close() }
                runCatching { handle.close() }
                courierState.clearSecrets()
            }
        } catch (cancelled: CancellationException) {
            runCatching { startedBroadcaster?.close() }
            runCatching { startedHandle?.close() }
            courierState.clearSecrets()
            throw cancelled
        } catch (e: Exception) {
            runCatching { startedBroadcaster?.close() }
            runCatching { startedHandle?.close() }
            courierState.clearSecrets()
            PosDiag.warn("setup.lan_pairing", "courier_start_failed", error = e)
            withSetupLock(gate) {
                if (!isRetiringLocked() && courierStartGeneration == request.generation) {
                    lanPairingStatus = LocalText(
                        "Could not start LAN pairing listener. Check local network settings or use offline .bin exchange.",
                        "تعذر بدء مستمع اقتران الشبكة المحلية. تحقق من إعدادات الشبكة المحلية أو استخدم تبادل ملفات .bin غير المتصل.",
                    )
                    lanPairingStatusCaution = true
                    publishLocked()
                }
            }
        }
    }

    fun stopLanPairingCourier() {
        withSetupLock(gate) {
            stopLanPairingCourierLocked()
            publishLocked()
        }
    }

    fun acceptLanPairingInvite(rawCode: String) {
        withSetupLock(gate) {
            val view = currentViewLocked()
            if (isRetiringLocked() || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.FRESH_TARGET
            ) return@withSetupLock
            val parsed = LocalLanPairingInviteV1.parse(rawCode)
            if (parsed == null) {
                lanPairingStatus = LocalText(
                    "Invalid pairing code. Select your store from LAN discovery or enter the Master's IP and port.",
                    "رمز الاقتران غير صالح. اختر متجرك من الاكتشاف التلقائي عبر الشبكة أو أدخل عنوان IP والمنفذ الخاصين بالجهاز الرئيسي.",
                )
                lanPairingStatusCaution = true
            } else {
                lanPairingInvite = parsed
                lanPairingStatus = LocalText(
                    "Pairing code loaded (${parsed.shortVerificationCode} · ${parsed.hostAddress}:${parsed.hostPort}). Branch details filled automatically.",
                    "تم تحميل رمز الاقتران (\u2066${parsed.shortVerificationCode}\u2069 · \u2066${parsed.hostAddress}:${parsed.hostPort}\u2069). تمت تعبئة معرّفات الفرع تلقائيًا.",
                )
                lanPairingStatusCaution = false
            }
            publishLocked()
        }
    }

    fun stopLanPairingCourierLocked() {
        courierStartGeneration += 1L
        lanPairingExpiryJob?.cancel()
        lanPairingExpiryJob = null
        manualProbeJob?.cancel()
        manualProbeJob = null
        lanDiscoveryPruneJob?.cancel()
        lanDiscoveryPruneJob = null
        runCatching { lanDiscoveryBroadcaster?.close() }
        lanDiscoveryBroadcaster = null
        runCatching { lanDiscoveryScanner?.close() }
        lanDiscoveryScanner = null
        discoveredLanBeacons.clear()
        runCatching { lanPairingServer?.close() }
        lanPairingServer = null
        lanPairingState?.clearSecrets()
        lanPairingState = null
        lanPairingInvite = null
        lanPairingStatus = null
        lanPairingStatusCaution = false
    }

    fun lanCourierViewLocked(
        pairingDeviceId: DomainId?,
        challengeDigest: String?,
        incomingDeviceName: String?,
    ): LocalLanPairingCourierView {
        val view = currentViewLocked()
        if (isRetiringLocked() || view.locked) return LocalLanPairingCourierView()
        val state = lanPairingState
        val invite = lanPairingInvite
        val matchCode = if (invite != null && pairingDeviceId != null && !challengeDigest.isNullOrBlank()) {
            computePairingMatchCodeV1(
                scope = invite.scope,
                sessionTag = invite.pairingToken,
                deviceId = pairingDeviceId,
                materialDigestHex = challengeDigest,
            )
        } else {
            null
        }
        return LocalLanPairingCourierView(
            active = lanPairingServer != null || invite != null,
            invite = invite,
            identityReceivedOnLan = state?.hasIdentity() == true,
            challengePublishedOnLan = state?.hasChallenge() == true,
            possessionReceivedOnLan = state?.hasPossession() == true,
            approvedMasterPublishedOnLan = state?.hasApprovedMaster() == true,
            statusMessage = lanPairingStatus,
            statusCaution = lanPairingStatusCaution,
            matchCode = matchCode,
            incomingDeviceName = incomingDeviceName,
            manualHostPortHint = invite?.let { "${it.hostAddress}:${it.hostPort}" },
        )
    }

    private companion object {
        const val MAX_DISCOVERED_LAN_BEACONS: Int = 64
        val LAN_BEACON_TTL = 8.seconds
    }
}
