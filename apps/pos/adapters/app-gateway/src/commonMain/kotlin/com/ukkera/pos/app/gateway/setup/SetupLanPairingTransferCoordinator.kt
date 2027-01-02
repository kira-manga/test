package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentOutcome
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.types.DomainId

/**
 * Owns LAN pairing document transfer ceremonies between Master courier and Fresh Device Target
 * (`receiveFreshDevice*FromLan`, `publish*ToLan`, `sendFreshDevice*OverLan`, `fetch*FromLan`)
 * for [LocalSetupCoordinator].
 */
internal class SetupLanPairingTransferCoordinator(private val host: SetupCoordinatorHost) {

    fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId) {
        host.start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = host.deviceAdmission.requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            val bytes = withSetupLock(host.gate) { host.lanPairing.currentCourierStateLocked()?.copyIdentity() }
            if (bytes == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText(
                            "No device identity received yet over LAN. Ask the new device to send its identity first.",
                            "لم تصل هوية الجهاز عبر الشبكة المحلية بعد. اطلب من الجهاز الجديد إرسال هويته أولًا.",
                        ),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation(clear = { bytes.fill(0) }) {
                if (!host.freshDevicePairing.freshMasterCurrent(target, client, original)) return@setupOperation
                val decoded = try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.SDK_IDENTITY.maximumBytes)
                    LocalDevicePairingSdkIdentityV2.decode(bytes)
                } catch (e: Exception) {
                    PosDiag.warn("setup.lan_pairing", "master_identity_decode_failed", fields = mapOf("bytes" to bytes.size.toString()), error = e)
                    host.freshDeviceTarget.freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                    return@setupOperation
                }
                PosDiag.info("setup.lan_pairing", "master_identity_received", fields = mapOf("bytes" to bytes.size.toString()))
                original.retainIdentity(decoded)
                original.document = LocalSetupPairingDocumentView(
                    LocalSetupPairingDocumentKind.SDK_IDENTITY,
                    LocalSetupPairingDocumentOutcome.IMPORTED,
                    bytes.size,
                )
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusLocked(
                        LocalText(
                            "Device identity received over LAN (${bytes.size} bytes). Review and prepare the challenge.",
                            "تم استلام هوية الجهاز عبر الشبكة المحلية (${bytes.size} بايت). راجعها وحضّر التحدي.",
                        ),
                        caution = false,
                    )
                }
                host.freshDevicePairing.presentFreshMaster(original, host.freshDevicePairing.freshMasterStage(original))
            }
        }
    }

    fun publishFreshDeviceChallengeToLan(reviewId: DomainId) {
        host.start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = host.deviceAdmission.requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            val courierState = withSetupLock(host.gate) { host.lanPairing.currentCourierStateLocked() }
            if (courierState == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText(
                            "Start LAN pairing first before publishing the challenge over LAN.",
                            "ابدأ الاقتران عبر الشبكة المحلية أولًا قبل نشر التحدي عبر الشبكة.",
                        ),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation {
                if (!host.freshDevicePairing.readFreshMasterAction(target, client, original)) return@setupOperation
                val bytes = requireNotNull(original.action).challenge.copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.CHALLENGE.maximumBytes)
                    if (!host.freshDevicePairing.freshMasterCurrent(target, client, original)) return@setupOperation
                    courierState.publishChallenge(bytes)
                    original.document = LocalSetupPairingDocumentView(
                        LocalSetupPairingDocumentKind.CHALLENGE,
                        LocalSetupPairingDocumentOutcome.EXPORTED,
                        bytes.size,
                    )
                    withSetupLock(host.gate) {
                        host.lanPairing.setPairingStatusLocked(
                            LocalText(
                                "Challenge published over LAN (${bytes.size} bytes). Tap 'Fetch challenge over LAN' on the new device.",
                                "تم نشر التحدي عبر الشبكة المحلية (${bytes.size} بايت). اضغط «جلب التحدي عبر الشبكة» على الجهاز الجديد.",
                            ),
                            caution = false,
                        )
                    }
                    host.freshDevicePairing.presentFreshMaster(original, host.freshDevicePairing.freshMasterStage(original))
                } finally { bytes.fill(0) }
            }
        }
    }

    fun receiveFreshDevicePossessionFromLan(reviewId: DomainId) {
        host.start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = host.deviceAdmission.requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireOriginal(original.action != null)
            val bytes = withSetupLock(host.gate) { host.lanPairing.currentCourierStateLocked()?.copyPossession() }
            if (bytes == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText(
                            "No signed device response received yet over LAN. Ask the new device to sign and send its proof.",
                            "لم تصل استجابة الجهاز الموقّعة عبر الشبكة بعد. اطلب من الجهاز الجديد توقيع الإثبات وإرساله.",
                        ),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation(clear = { bytes.fill(0) }) {
                if (!host.freshDevicePairing.freshMasterCurrent(target, client, original)) return@setupOperation
                val decoded = try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.POSSESSION.maximumBytes)
                    LocalDevicePairingPossession.decode(bytes)
                } catch (failure: Exception) {
                    PosDiag.warn("setup.lan_pairing", "possession_decode_failed",
                        fields = mapOf("bytes" to bytes.size.toString()), error = failure)
                    host.freshDeviceTarget.freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                    return@setupOperation
                }
                original.retainPossession(decoded)
                original.document = LocalSetupPairingDocumentView(
                    LocalSetupPairingDocumentKind.POSSESSION,
                    LocalSetupPairingDocumentOutcome.IMPORTED,
                    bytes.size,
                )
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusLocked(
                        LocalText(
                            "Signed device proof received over LAN (${bytes.size} bytes). Verify proof and proceed to Company Head approval.",
                            "تم استلام إثبات الجهاز الموقّع عبر الشبكة المحلية (${bytes.size} بايت). تحقّق من الإثبات وتابع اعتماد رئيس الشركة.",
                        ),
                        caution = false,
                    )
                }
                host.freshDevicePairing.presentFreshMaster(original, host.freshDevicePairing.freshMasterStage(original))
            }
        }
    }

    fun publishApprovedPairingMasterToLan(reviewId: DomainId) {
        host.start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = host.deviceAdmission.requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            val courierState = withSetupLock(host.gate) { host.lanPairing.currentCourierStateLocked() }
            if (courierState == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText(
                            "Start LAN pairing first to deliver the Master approval over LAN.",
                            "ابدأ الاقتران عبر الشبكة المحلية أولًا لتسليم اعتماد الجهاز الرئيسي عبر الشبكة.",
                        ),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation {
                if (!host.freshDevicePairing.readFreshMasterAction(target, client, original)) return@setupOperation
                requireOriginal(original.nativeConfirmed && original.action?.phase == LocalDevicePairingPhase.APPROVED)
                val approval = when (val read = client.recoverDevicePairingApproval(requireNotNull(original.action).originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> read.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (host.freshDevicePairing.freshMasterCurrent(target, client, original)) {
                            host.freshDeviceTarget.freshDocumentFailure(authorityProblem(read))
                        }
                        return@setupOperation
                    }
                }
                if (!host.freshDevicePairing.freshMasterCurrent(target, client, original)) return@setupOperation
                requireOriginal(
                    approval.originalActionId == original.action?.originalActionId &&
                        approval.challengeDigest == original.action?.challenge?.challengeDigest,
                )
                val bytes = LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
                    courierState.publishApprovedMaster(bytes)
                    original.document = LocalSetupPairingDocumentView(
                        LocalSetupPairingDocumentKind.APPROVED_MASTER,
                        LocalSetupPairingDocumentOutcome.EXPORTED,
                        bytes.size,
                    )
                    withSetupLock(host.gate) {
                        host.lanPairing.setPairingStatusLocked(
                            LocalText(
                                "Approved Master root published over LAN (${bytes.size} bytes). Tap 'Fetch Master approval over LAN' on the new device.",
                                "تم نشر أصل واعتماد الجهاز الرئيسي عبر الشبكة المحلية (${bytes.size} بايت). اضغط «جلب اعتماد الرئيسي عبر الشبكة» على الجهاز الجديد.",
                            ),
                            caution = false,
                        )
                    }
                    host.freshDevicePairing.presentFreshMaster(original, host.freshDevicePairing.freshMasterStage(original))
                } finally { bytes.fill(0) }
            }
        }
    }

    fun sendFreshDeviceIdentityOverLan(reviewId: DomainId) {
        host.start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val invite = withSetupLock(host.gate) { host.lanPairing.currentInviteLocked() }
            if (invite == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا."),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation {
                if (!host.freshDeviceTarget.readFreshTarget(owner, original, readPossession = false)) return@setupOperation
                val bytes = requireNotNull(original.identity).copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.SDK_IDENTITY.maximumBytes)
                    if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                    when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.PUT_IDENTITY, bytes)) {
                        is LanPairingClientResult.Ok -> {
                            if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.SDK_IDENTITY,
                                LocalSetupPairingDocumentOutcome.EXPORTED,
                                bytes.size,
                            )
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusLocked(
                                    LocalText(
                                        "Device identity sent to Master over LAN (${bytes.size} bytes). Prepare the challenge on the Master, then fetch it here.",
                                        "تم إرسال هوية الجهاز إلى الرئيسي عبر الشبكة المحلية (${bytes.size} بايت). حضّر التحدي على الرئيسي ثم اجلبه هنا.",
                                    ),
                                    caution = false,
                                )
                            }
                            host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        }
                        LanPairingClientResult.Pending, is LanPairingClientResult.Failed -> {
                            val detail = localizedLanPairingFailure(res)
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusAndPublishLocked(
                                    LocalText(
                                        "Could not send identity over LAN: ${detail.english}",
                                        "تعذر إرسال الهوية عبر الشبكة: ${detail.arabic}",
                                    ),
                                    caution = true,
                                )
                            }
                        }
                    }
                } finally { bytes.fill(0) }
            }
        }
    }

    fun fetchFreshDeviceChallengeFromLan(reviewId: DomainId) {
        host.start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            requireOriginal(original.identity != null)
            val invite = withSetupLock(host.gate) { host.lanPairing.currentInviteLocked() }
            if (invite == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا."),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation {
                when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE)) {
                    is LanPairingClientResult.Ok -> {
                        val bytes = res.bytes
                        try {
                            if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                            requireOriginal(!original.continuationAttempted && (original.responseCycle == 0 || original.continuationConfirmed))
                            requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.CHALLENGE.maximumBytes)
                            original.retainChallenge(LocalDevicePairingChallenge.decode(bytes))
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.CHALLENGE,
                                LocalSetupPairingDocumentOutcome.IMPORTED,
                                bytes.size,
                            )
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusLocked(
                                    LocalText(
                                        "Master challenge received over LAN (${bytes.size} bytes). Review and sign the response below.",
                                        "تم استلام تحدي الرئيسي عبر الشبكة المحلية (${bytes.size} بايت). راجعه ووقّع الاستجابة أدناه.",
                                    ),
                                    caution = false,
                                )
                            }
                            host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        } catch (failure: Exception) {
                            PosDiag.warn("setup.lan_pairing", "challenge_decode_failed",
                                fields = mapOf("bytes" to bytes.size.toString()), error = failure)
                            host.freshDeviceTarget.freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                        } finally { bytes.fill(0) }
                    }
                    LanPairingClientResult.Pending -> withSetupLock(host.gate) {
                        host.lanPairing.updatePendingPairingStatusIfChangedLocked(
                            LocalText(
                                "Master has not published the challenge yet. Prepare & publish it on the Master, then tap again.",
                                "لم ينشر الجهاز الرئيسي التحدي بعد. حضّره وانشره على الرئيسي ثم اضغط مجددًا.",
                            ),
                        )
                    }
                    is LanPairingClientResult.Failed -> {
                        val detail = localizedLanPairingFailure(res)
                        withSetupLock(host.gate) {
                            host.lanPairing.setPairingStatusAndPublishLocked(
                                LocalText(
                                    "Could not fetch challenge over LAN: ${detail.english}",
                                    "تعذر جلب التحدي عبر الشبكة: ${detail.arabic}",
                                ),
                                caution = true,
                            )
                        }
                    }
                }
            }
        }
    }

    fun sendFreshDevicePossessionOverLan(reviewId: DomainId) {
        host.start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val invite = withSetupLock(host.gate) { host.lanPairing.currentInviteLocked() }
            if (invite == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا."),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation {
                if (!host.freshDeviceTarget.readFreshTarget(owner, original, readPossession = true)) return@setupOperation
                val bytes = requireNotNull(original.possession).copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.POSSESSION.maximumBytes)
                    if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                    when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.PUT_POSSESSION, bytes)) {
                        is LanPairingClientResult.Ok -> {
                            if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.POSSESSION,
                                LocalSetupPairingDocumentOutcome.EXPORTED,
                                bytes.size,
                            )
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusLocked(
                                    LocalText(
                                        "Signed proof sent to Master over LAN (${bytes.size} bytes). Complete Company Head approval on the Master, then fetch approval here.",
                                        "تم إرسال الإثبات الموقّع إلى الرئيسي عبر الشبكة (${bytes.size} بايت). أكمل اعتماد رئيس الشركة على الرئيسي ثم اجلب الاعتماد هنا.",
                                    ),
                                    caution = false,
                                )
                            }
                            host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        }
                        LanPairingClientResult.Pending, is LanPairingClientResult.Failed -> {
                            val detail = localizedLanPairingFailure(res)
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusAndPublishLocked(
                                    LocalText(
                                        "Could not send proof over LAN: ${detail.english}",
                                        "تعذر إرسال الإثبات عبر الشبكة: ${detail.arabic}",
                                    ),
                                    caution = true,
                                )
                            }
                        }
                    }
                } finally { bytes.fill(0) }
            }
        }
    }

    fun fetchApprovedPairingMasterFromLan(reviewId: DomainId) {
        host.start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            requireOriginal(original.identity != null)
            val invite = withSetupLock(host.gate) { host.lanPairing.currentInviteLocked() }
            if (invite == null) {
                withSetupLock(host.gate) {
                    host.lanPairing.setPairingStatusAndPublishLocked(
                        LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا."),
                        caution = true,
                    )
                }
                return@start setupOperation {}
            }
            setupOperation {
                requireOriginal(!original.continuationAttempted)
                // Avoid re-running heavy native Keystore/POSIX continuity checks on every 1.5s
                // read-only LAN poll tick when the possession proof is already retained in memory.
                if (original.possession == null && !host.freshDeviceTarget.readFreshTarget(owner, original)) return@setupOperation
                requireOriginal(original.possession != null)
                when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED)) {
                    is LanPairingClientResult.Ok -> {
                        val bytes = res.bytes
                        try {
                            if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                            requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
                            original.retainMasterTransfer(LocalDevicePairingMasterTransfer.decode(bytes))
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.APPROVED_MASTER,
                                LocalSetupPairingDocumentOutcome.IMPORTED,
                                bytes.size,
                            )
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusLocked(
                                    LocalText(
                                        "Master approval & root received over LAN (${bytes.size} bytes). Verify and retain the Master below.",
                                        "تم استلام اعتماد وأصل الجهاز الرئيسي عبر الشبكة (${bytes.size} بايت). تحقّق من الرئيسي واحفظه أدناه.",
                                    ),
                                    caution = false,
                                )
                            }
                            host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        } catch (failure: Exception) {
                            PosDiag.warn("setup.lan_pairing", "approved_master_decode_failed",
                                fields = mapOf("bytes" to bytes.size.toString()), error = failure)
                            host.freshDeviceTarget.freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                        } finally { bytes.fill(0) }
                    }
                    LanPairingClientResult.Pending -> withSetupLock(host.gate) {
                        host.lanPairing.updatePendingPairingStatusIfChangedLocked(
                            LocalText(
                                "Master approval is not published yet. Complete Company Head approval on the Master and tap 'Send approval over LAN', then retry here.",
                                "لم يُنشر اعتماد الجهاز الرئيسي بعد. أكمل اعتماد رئيس الشركة على الرئيسي واضغط «نشر الاعتماد عبر الشبكة» ثم أعد المحاولة.",
                            ),
                        )
                    }
                    is LanPairingClientResult.Failed -> {
                        val detail = localizedLanPairingFailure(res)
                        withSetupLock(host.gate) {
                            host.lanPairing.setPairingStatusAndPublishLocked(
                                LocalText(
                                    "Could not fetch Master approval over LAN: ${detail.english}",
                                    "تعذر جلب اعتماد الرئيسي عبر الشبكة: ${detail.arabic}",
                                ),
                                caution = true,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun localizedLanPairingFailure(result: LanPairingClientResult): LocalText = when (result) {
        LanPairingClientResult.Pending -> LocalText("Pending", "قيد الانتظار")
        is LanPairingClientResult.Failed -> {
            val raw = result.reason.trim()
            when {
                raw.contains("timeout", ignoreCase = true) || raw.contains("timed out", ignoreCase = true) ->
                    LocalText("Connection timed out", "انتهت مهلة الاتصال")
                raw.contains("refused", ignoreCase = true) ->
                    LocalText("Master refused connection", "رفض الجهاز الرئيسي الاتصال")
                raw.contains("unreachable", ignoreCase = true) || raw.contains("no route", ignoreCase = true) ->
                    LocalText("Master is unreachable on this network", "تعذر الوصول إلى الجهاز الرئيسي على هذه الشبكة")
                raw.contains("expired", ignoreCase = true) ->
                    LocalText("Pairing code expired", "انتهت صلاحية رمز الاقتران")
                raw.contains("unauthorized", ignoreCase = true) || raw.contains("forbidden", ignoreCase = true) ||
                    raw.contains("invalid token", ignoreCase = true) || raw.contains("code", ignoreCase = true) ->
                    LocalText("Pairing code was rejected by Master", "رفض الجهاز الرئيسي رمز الاقتران")
                raw.isEmpty() ->
                    LocalText("Network error", "خطأ في الشبكة")
                else ->
                    LocalText(raw, "خطأ في الاتصال عبر الشبكة ($raw)")
            }
        }
        is LanPairingClientResult.Ok -> LocalText("Completed", "مكتمل")
    }
}
