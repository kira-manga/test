package com.ukkera.pos.app.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ukkera.pos.app.LocalLanConnectionBannerState
import com.ukkera.pos.app.LocalLanConnectionBannerStatus
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.security.LocalSetupCompositionMode

/** Shared 5-route local station entry router used across Android and iOS station shells. */
public enum class LocalStationEntryRoute {
    CHOICE,
    SETUP,
    TRAINING_SETUP,
    EMPLOYEE,
    TRAINING_EMPLOYEE,
}

/** Resolves the initial UI language from a BCP-47 / ISO-639 platform language tag. */
public fun defaultAppLanguageForTag(languageTag: String?): AppLanguage {
    val normalized = languageTag?.trim().orEmpty()
    return if (
        normalized.equals("ar", ignoreCase = true) ||
        normalized.startsWith("ar-", ignoreCase = true) ||
        normalized.startsWith("ar_", ignoreCase = true)
    ) {
        AppLanguage.ARABIC
    } else {
        AppLanguage.ENGLISH
    }
}

/** Projects a [LocalSetupLanView] into the top-bar LAN client reconnection banner state. */
public fun LocalSetupLanView?.toLanConnectionBannerState(): LocalLanConnectionBannerState = when {
    this?.role != LocalSetupLanRole.CLIENT -> LocalLanConnectionBannerState()
    status == LocalSetupLanStatus.CONNECTING -> LocalLanConnectionBannerState(
        LocalLanConnectionBannerStatus.RECONNECTING,
        endpoint?.address,
        endpoint?.port,
    )
    status == LocalSetupLanStatus.UNAVAILABLE -> LocalLanConnectionBannerState(
        LocalLanConnectionBannerStatus.OFFLINE,
        endpoint?.address,
        endpoint?.port,
    )
    else -> LocalLanConnectionBannerState()
}

/** Returns true when this station is actively hosting either a Live or Training local Master. */
public fun isHostingLocalMaster(
    localRoleIsMaster: Boolean,
    trainingRoleIsMaster: Boolean,
    liveLan: LocalSetupLanView?,
    trainingLan: LocalSetupLanView?,
    extraForegroundHosting: Boolean = false,
): Boolean = extraForegroundHosting ||
    localRoleIsMaster ||
    trainingRoleIsMaster ||
    (liveLan?.role == LocalSetupLanRole.HOST && liveLan.status == LocalSetupLanStatus.LISTENING) ||
    (trainingLan?.role == LocalSetupLanRole.HOST && trainingLan.status == LocalSetupLanStatus.LISTENING)

/** Canonical default export filename for binary pairing documents across Desktop and Android. */
public fun LocalSetupPairingDocumentKind.defaultExportFileName(): String = when (this) {
    LocalSetupPairingDocumentKind.SDK_IDENTITY -> "ukkera-device-sdk-identity-v2.bin"
    LocalSetupPairingDocumentKind.CHALLENGE -> "ukkera-device-pairing-challenge-v2.bin"
    LocalSetupPairingDocumentKind.POSSESSION -> "ukkera-device-pairing-possession-v2.bin"
    LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT -> "ukkera-device-pairing-unsigned-retirement-v1.bin"
    LocalSetupPairingDocumentKind.APPROVED_MASTER -> "ukkera-device-pairing-approved-master-v1.bin"
}

/**
 * Shared 5-route local station entry router for platforms hosting both Live and Training
 * compositions in-process (Android and iOS).
 */
@Composable
public fun LocalStationEntryContent(
    route: LocalStationEntryRoute,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onChooseRoute: (LocalStationEntryRoute) -> Unit,
    onStartTraining: () -> Unit,
    liveRuntime: UkkeraRuntime,
    trainingRuntime: UkkeraRuntime,
    liveSetupController: LocalSetupController?,
    liveSetupPhase: LocalSetupConnectionPhase,
    onRetryLiveSetup: (() -> Unit)?,
    trainingSetupController: LocalSetupController?,
    trainingSetupPhase: LocalSetupConnectionPhase,
    onRetryTrainingSetup: (() -> Unit)?,
    onTrainingSetupBack: () -> Unit,
    liveLan: LocalSetupLanView?,
    canManageLivePolicies: Boolean,
    canManageTrainingPolicies: Boolean,
    hasTrainingEmployeeRole: Boolean,
    liveEmployeePolicyTarget: LocalSetupEmployeePolicyTarget?,
    onLiveEmployeePolicyTargetChange: (LocalSetupEmployeePolicyTarget?) -> Unit,
    trainingEmployeePolicyTarget: LocalSetupEmployeePolicyTarget?,
    onTrainingEmployeePolicyTargetChange: (LocalSetupEmployeePolicyTarget?) -> Unit,
    preferredLiveArea: AppArea?,
    onPreferredLiveAreaChange: (AppArea?) -> Unit,
    preferredTrainingArea: AppArea?,
    onPreferredTrainingAreaChange: (AppArea?) -> Unit,
    lanPermissionGranted: Boolean = true,
    onRequestLanPermission: (() -> Unit)? = null,
    hosting: Boolean,
    iosForegroundOnly: Boolean = false,
) {
    when (route) {
        LocalStationEntryRoute.CHOICE -> LocalEntryScreen(
            language = language,
            onLanguageChange = onLanguageChange,
            onSetup = { onChooseRoute(LocalStationEntryRoute.SETUP) },
            onEmployee = { onChooseRoute(LocalStationEntryRoute.EMPLOYEE) },
            onDemo = onStartTraining,
            onTrainingEmployee = if (hasTrainingEmployeeRole) {
                { onChooseRoute(LocalStationEntryRoute.TRAINING_EMPLOYEE) }
            } else null,
        )
        LocalStationEntryRoute.SETUP -> {
            if (liveSetupController == null) {
                LocalSetupConnectionScreen(
                    phase = liveSetupPhase,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onRetry = onRetryLiveSetup,
                    onBack = { onChooseRoute(LocalStationEntryRoute.CHOICE) },
                )
            } else {
                LocalSetupScreen(
                    controller = liveSetupController,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onBack = { onChooseRoute(LocalStationEntryRoute.CHOICE) },
                    onOpenRegister = {
                        onPreferredLiveAreaChange(null)
                        onChooseRoute(LocalStationEntryRoute.EMPLOYEE)
                    },
                    onOpenPeoplePermissions = {
                        onPreferredLiveAreaChange(AppArea.PEOPLE)
                        onChooseRoute(LocalStationEntryRoute.EMPLOYEE)
                    },
                    employeePolicyTarget = liveEmployeePolicyTarget,
                    onEmployeePolicyTargetCleared = { onLiveEmployeePolicyTargetChange(null) },
                    lanPermissionGranted = lanPermissionGranted,
                    onRequestLanPermission = onRequestLanPermission,
                )
            }
        }
        LocalStationEntryRoute.TRAINING_SETUP -> {
            if (trainingSetupController == null) {
                LocalSetupConnectionScreen(
                    phase = trainingSetupPhase,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onRetry = onRetryTrainingSetup,
                    onBack = { onChooseRoute(LocalStationEntryRoute.CHOICE) },
                )
            } else {
                LocalSetupScreen(
                    controller = trainingSetupController,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onBack = onTrainingSetupBack,
                    compositionMode = LocalSetupCompositionMode.TRAINING,
                    onOpenRegister = {
                        onPreferredTrainingAreaChange(null)
                        onChooseRoute(LocalStationEntryRoute.TRAINING_EMPLOYEE)
                    },
                    onOpenPeoplePermissions = {
                        onPreferredTrainingAreaChange(AppArea.PEOPLE)
                        onChooseRoute(LocalStationEntryRoute.TRAINING_EMPLOYEE)
                    },
                    employeePolicyTarget = trainingEmployeePolicyTarget,
                    onEmployeePolicyTargetCleared = { onTrainingEmployeePolicyTargetChange(null) },
                    lanPermissionGranted = lanPermissionGranted,
                    onRequestLanPermission = onRequestLanPermission,
                )
            }
        }
        LocalStationEntryRoute.EMPLOYEE -> {
            val activePresentation by liveRuntime.presentation.collectAsState()
            LaunchedEffect(activePresentation.language) {
                if (activePresentation.language != language) {
                    onLanguageChange(activePresentation.language)
                }
            }
            UkkeraApp(
                runtime = liveRuntime,
                onExitRequest = { onChooseRoute(LocalStationEntryRoute.CHOICE) },
                onLocalSetupRequest = { onChooseRoute(LocalStationEntryRoute.SETUP) },
                onEmployeePolicyRequest = if (canManageLivePolicies) {
                    { target ->
                        onChooseRoute(LocalStationEntryRoute.SETUP)
                        onLiveEmployeePolicyTargetChange(target)
                    }
                } else null,
                preferredInitialArea = preferredLiveArea,
                onPreferredInitialAreaConsumed = { onPreferredLiveAreaChange(null) },
                lanConnectionBanner = liveLan.toLanConnectionBannerState(),
                onRetryLanReconnect = liveSetupController?.let { ctrl -> { ctrl.recoverLanClient() } },
                localSetupController = liveSetupController,
            )
        }
        LocalStationEntryRoute.TRAINING_EMPLOYEE -> {
            val activePresentation by trainingRuntime.presentation.collectAsState()
            val activeNav by trainingRuntime.navigator.state.collectAsState()
            LaunchedEffect(trainingRuntime, language) {
                TrainingWorkspace.setDisplayLanguage(language)
                trainingRuntime.changeLanguage(language)
                if (!hasTrainingEmployeeRole &&
                    activeNav.root == SecurityRoot.BOOTSTRAP &&
                    !trainingRuntime.closed
                ) {
                    trainingRuntime.openTraining(company = false, token = trainingRuntime.navigator.token())
                }
            }
            LaunchedEffect(activePresentation.language) {
                if (activePresentation.language != language) {
                    onLanguageChange(activePresentation.language)
                }
            }
            // Instant simulated Training Mode returns directly to Choice when exited/locked.
            val simulatedSandbox = activePresentation.training || !hasTrainingEmployeeRole
            LaunchedEffect(simulatedSandbox, activeNav.root, activeNav.rootGeneration) {
                if (simulatedSandbox && activeNav.root == SecurityRoot.BOOTSTRAP && activeNav.rootGeneration > 0) {
                    onChooseRoute(LocalStationEntryRoute.CHOICE)
                }
            }
            UkkeraApp(
                runtime = trainingRuntime,
                onExitRequest = { onChooseRoute(LocalStationEntryRoute.CHOICE) },
                onLocalSetupRequest = if (simulatedSandbox) null else ({ onChooseRoute(LocalStationEntryRoute.TRAINING_SETUP) }),
                onEmployeePolicyRequest = if (!simulatedSandbox && canManageTrainingPolicies) {
                    { target ->
                        onChooseRoute(LocalStationEntryRoute.TRAINING_SETUP)
                        onTrainingEmployeePolicyTargetChange(target)
                    }
                } else null,
                preferredInitialArea = preferredTrainingArea,
                onPreferredInitialAreaConsumed = { onPreferredTrainingAreaChange(null) },
                localSetupController = if (simulatedSandbox) null else trainingSetupController,
            )
        }
    }
    LocalMasterOperatingNotice(hosting, language, iosForegroundOnly = iosForegroundOnly)
}
