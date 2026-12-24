package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalLanPairingCourierView
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.computePairingMatchCodeV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
) {
    private var lanPairingServer: LanPairingServerHandle? = null
    private var lanPairingState: LanPairingCourierState? = null
    private var lanPairingInvite: LocalLanPairingInviteV1? = null
    private var lanPairingExpiryJob: Job? = null
    private var lanPairingStatus: LocalText? = null
    private var lanPairingStatusCaution: Boolean = false
    private var lanDiscoveryBroadcaster: LanDiscoveryHandle? = null
    private var lanDiscoveryScanner: LanDiscoveryHandle? = null
    private val discoveredLanBeacons = LinkedHashMap<String, LocalLanPairingBeaconV1>()
    private var manualProbeStatus: LocalText? = null
    private var manualProbeJob: Job? = null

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
        return if (isRetiringLocked() || view.locked) emptyList() else discoveredLanBeacons.values.toList()
    }

    fun manualProbeStatusLocked(): LocalText? {
        val view = currentViewLocked()
        return if (isRetiringLocked() || view.locked) null else manualProbeStatus
    }

    fun startLanPairingDiscovery() {
        withSetupLock(gate) {
            val view = currentViewLocked()
            if (isRetiringLocked() || view.locked) return@withSetupLock
            if (lanDiscoveryScanner != null) return@withSetupLock
            manualProbeStatus = null
            lanDiscoveryScanner = startLanDiscoveryScanner(scope) { beacon ->
                withSetupLock(gate) {
                    if (!isRetiringLocked() && lanDiscoveryScanner != null) {
                        val existing = discoveredLanBeacons[beacon.key]
                        if (existing != beacon) {
                            discoveredLanBeacons[beacon.key] = beacon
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
            runCatching { lanDiscoveryScanner?.close() }
            lanDiscoveryScanner = null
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
                                discoveredLanBeacons[beacon.key] = beacon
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
            runCatching { lanDiscoveryScanner?.close() }
            lanDiscoveryScanner = null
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
        withSetupLock(gate) {
            val view = currentViewLocked()
            if (isRetiringLocked() || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER
            ) return@withSetupLock
            val masterScope = activeMasterScopeLocked() ?: return@withSetupLock
            val trimmed = bindAddress.trim()
            if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(trimmed)) {
                lanPairingStatus = LocalText(
                    "Select or enter a private LAN IPv4 address (e.g. 192.168.x.x or 10.x.x.x) to host LAN pairing.",
                    "اختر أو أدخل عنوان IPv4 خاص بالشبكة المحلية (مثل 192.168.x.x أو 10.x.x.x) لاستضافة الاقتران عبر الشبكة المحلية.",
                )
                lanPairingStatusCaution = true
                publishLocked()
                return@withSetupLock
            }
            stopLanPairingCourierLocked()
            val token = DomainId.random().value.replace("-", "").lowercase()
            val courierState = LanPairingCourierState(token) {
                withSetupLock(gate) { publishLocked() }
            }
            var startedHandle: LanPairingServerHandle? = null
            try {
                val handle = startLanPairingServer(trimmed, courierState, scope)
                startedHandle = handle
                val masterRpcPort = activeLanHostPortLocked()
                val invite = LocalLanPairingInviteV1(
                    scope = masterScope,
                    hostAddress = handle.boundAddress,
                    hostPort = handle.boundPort,
                    pairingToken = token,
                    masterRpcPort = masterRpcPort,
                )
                val profile = readBranchProfileDirect()
                val beacon = LocalLanPairingBeaconV1(
                    branchName = profile?.branchName?.ifBlank { null } ?: view.native?.branchName ?: "Main Branch",
                    companyName = view.company?.companyName ?: profile?.branchName ?: "Ukkera POS",
                    businessType = profile?.businessType ?: LocalBusinessType.RETAIL,
                    scope = invite.scope,
                    hostAddress = handle.boundAddress,
                    pairingPort = handle.boundPort,
                    sessionTag = token,
                    masterFingerprintShort = view.native?.targetFingerprint?.take(12).orEmpty(),
                    masterRpcPort = masterRpcPort,
                )
                courierState.setPublicBeacon(beacon)
                lanDiscoveryBroadcaster = startLanDiscoveryBroadcaster(beacon, scope)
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
            } catch (cancelled: CancellationException) {
                runCatching { startedHandle?.close() }
                courierState.clearSecrets()
                throw cancelled
            } catch (e: Exception) {
                runCatching { startedHandle?.close() }
                courierState.clearSecrets()
                lanPairingStatus = LocalText(
                    "Could not start LAN pairing listener: ${e.message ?: "unavailable"}. Offline .bin exchange remains available.",
                    "تعذر بدء مستمع اقتران الشبكة المحلية: ${e.message ?: "غير متاح"}. يظل تبادل ملفات .bin غير المتصل متاحًا.",
                )
                lanPairingStatusCaution = true
            }
            publishLocked()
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
                    "Pairing code loaded (${parsed.shortVerificationCode} · ${parsed.hostAddress}:${parsed.hostPort}). Branch UUIDs filled automatically.",
                    "تم تحميل رمز الاقتران (\u2066${parsed.shortVerificationCode}\u2069 · \u2066${parsed.hostAddress}:${parsed.hostPort}\u2069). تمت تعبئة معرّفات الفرع تلقائيًا.",
                )
                lanPairingStatusCaution = false
            }
            publishLocked()
        }
    }

    fun stopLanPairingCourierLocked() {
        lanPairingExpiryJob?.cancel()
        lanPairingExpiryJob = null
        manualProbeJob?.cancel()
        manualProbeJob = null
        runCatching { lanDiscoveryBroadcaster?.close() }
        lanDiscoveryBroadcaster = null
        runCatching { lanDiscoveryScanner?.close() }
        lanDiscoveryScanner = null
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
}
