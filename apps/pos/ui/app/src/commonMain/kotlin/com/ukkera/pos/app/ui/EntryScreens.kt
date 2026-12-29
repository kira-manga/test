package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LOCAL_CREDENTIAL_ACCOUNT_MAX_LENGTH
import com.ukkera.pos.app.LOCAL_CREDENTIAL_DISPLAY_NAME_MAX_LENGTH
import com.ukkera.pos.app.LOCAL_CREDENTIAL_SECRET_MAX_LENGTH
import com.ukkera.pos.app.LocalEnrollmentMode
import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.SignInFailure
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.localEnrollmentInputSupported
import com.ukkera.pos.app.localSignInInputSupported
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*

@Composable
internal fun WelcomeScreen(runtime: UkkeraRuntime, token: NavigationToken, onLocalSetupRequest: (() -> Unit)? = null) {
    Surface(Modifier.fillMaxSize(), color = CanvasBg) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth.value / LocalDensity.current.fontScale >= 960
            val minContentHeight = (maxHeight - 72.dp).coerceAtLeast(0.dp)
            Box(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 36.dp else 16.dp, vertical = if (wide) 36.dp else 16.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (wide) {
                    Box(
                        Modifier.widthIn(max = 1040.dp).fillMaxWidth().heightIn(min = minContentHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WelcomeBrandPanel(Modifier.weight(0.95f))
                            WorkspaceChoices(runtime, token, Modifier.weight(1.05f), onLocalSetupRequest)
                        }
                    }
                } else {
                    WorkspaceChoices(
                        runtime,
                        token,
                        Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                        onLocalSetupRequest,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeBrandPanel(modifier: Modifier) {
    Surface(modifier, color = Forest, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Surface(color = PrimaryEmerald, shape = RoundedCornerShape(12.dp)) {
                PosIcon(Glyph.BAG, tint = Color.White, modifier = Modifier.padding(11.dp).size(22.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(copy(Copy.WELCOME), style = MaterialTheme.typography.headlineLarge, color = Color.White)
                Text(copy(Copy.WELCOME_BODY), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFD6E9DC))
            }
            HorizontalDivider(color = Color(0xFF284844))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BrandCapabilityItem(
                    title = posText(Res.string.pos_setup_fast_register_barcode_checkout_en, Res.string.pos_setup_fast_register_barcode_checkout_ar),
                    subtitle = posText(Res.string.pos_setup_built_for_retail_counters_caf_s_rest_en, Res.string.pos_setup_built_for_retail_counters_caf_s_rest_ar),
                )
                BrandCapabilityItem(
                    title = posText(Res.string.pos_setup_cash_drawer_shift_accountability_en, Res.string.pos_setup_cash_drawer_shift_accountability_ar),
                    subtitle = posText(Res.string.pos_setup_counted_drawer_closes_role_based_acc_en, Res.string.pos_setup_counted_drawer_closes_role_based_acc_ar),
                )
                BrandCapabilityItem(
                    title = posText(Res.string.pos_setup_local_first_branch_reliability_en, Res.string.pos_setup_local_first_branch_reliability_ar),
                    subtitle = posText(Res.string.pos_setup_runs_locally_on_your_branch_network_en, Res.string.pos_setup_runs_locally_on_your_branch_network_ar),
                )
            }
        }
    }
}

@Composable
private fun BrandCapabilityItem(title: String, subtitle: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(color = Color(0xFF1F4E45), shape = RoundedCornerShape(8.dp)) {
            PosIcon(Glyph.CHECK, tint = Color(0xFF6EE7B7), modifier = Modifier.padding(5.dp).size(16.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFC5DBCF))
        }
    }
}

@Composable
private fun WorkspaceChoices(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    modifier: Modifier,
    onLocalSetupRequest: (() -> Unit)?,
) {
    val presentation by runtime.presentation.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeading(copy(Copy.CHOOSE_WORKSPACE))

        PosCard {
            CardHeading(copy(Copy.BRANCH_SIGN_IN), copy(Copy.BRANCH_AUTH_HELP))
            PosPrimaryButton(
                text = copy(Copy.SIGN_IN),
                onClick = { runtime.openSignIn(company = false, token) },
                glyph = Glyph.PERSON,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(PosTestTags.WELCOME_BRANCH_SIGN_IN_BUTTON),
            )
            onLocalSetupRequest?.let { setup ->
                HorizontalDivider(color = Outline)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { if (!runtime.closed && runtime.navigator.isCurrent(token)) setup() },
                        modifier = Modifier.fillMaxWidth().touchTarget().testTag(PosTestTags.WELCOME_DEVICE_SETUP_BUTTON),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            posText(Res.string.pos_setup_device_setup_en, Res.string.pos_setup_device_setup_ar),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        posText(Res.string.pos_setup_connect_this_device_to_your_branch_en, Res.string.pos_setup_connect_this_device_to_your_branch_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
        }

        if (runtime.dependencies.centralServicesEnabled) {
            PosCard(subtle = true) {
                OutlinedButton(
                    onClick = { runtime.openSignIn(company = true, token) },
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(copy(Copy.COMPANY_SIGN_IN))
                }
                Text(copy(Copy.COMPANY_AUTH_HELP), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }

        if (onLocalSetupRequest == null) {
            TextButton(
                onClick = { runtime.openTraining(company = false, token) },
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) { Text(copy(Copy.START_TRAINING)) }
        }

        if (presentation.locallyLocked) Notice(copy(Copy.LOCK_NOTICE))
        if (presentation.revocationPending) Notice(copy(Copy.REVOCATION_PENDING), caution = true, code = "POS-ENT-014", screen = "entry.screens")
        presentation.sessionProblem?.let { Notice(localReadProblem(it, presentation.remoteMasterClient), caution = true, code = "POS-ENT-013", screen = "entry.screens") }
        LockedClientCleanup(runtime, token)

        ExpandableDetailsSection(
            title = posText(Res.string.pos_setup_about_this_device_en, Res.string.pos_setup_about_this_device_ar),
        ) {
            Notice(copy(Copy.BOOTSTRAP_NOTICE))
            if (!runtime.dependencies.centralServicesEnabled) {
                Notice(copy(Copy.CENTRAL_HELD))
            }
        }
    }
}

@Composable
internal fun SignInScreen(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    company: Boolean,
    onLocalSetupRequest: (() -> Unit)? = null,
    onMasterServiceRequest: (() -> Unit)? = null,
    onBackToEntry: (() -> Unit)? = null,
) {
    val presentation by runtime.presentation.collectAsState()
    val branchConfiguredFlow = if (company) null else runtime.dependencies.branchGateway.configuredFlow
    val reactiveBranchConfigured = branchConfiguredFlow?.collectAsState()?.value
    val configured = if (company) runtime.dependencies.centralServicesEnabled && runtime.dependencies.centralGateway.configured
        else (reactiveBranchConfigured ?: true) && runtime.dependencies.branchGateway.configured
    val secretMaxLength = if (company) LOCAL_CREDENTIAL_SECRET_MAX_LENGTH else runtime.dependencies.branchGateway.signInSecretMaxLength
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PrimaryEmerald,
        unfocusedBorderColor = InputOutline,
        focusedLabelColor = PrimaryEmerald,
        unfocusedLabelColor = Muted,
        disabledContainerColor = SurfaceSubtle,
        disabledBorderColor = Color(0xFF94A3B8),
        disabledLabelColor = Color(0xFF475569),
        disabledTextColor = Color(0xFF334155),
        disabledPlaceholderColor = Color(0xFF64748B),
    )
    var account by remember { mutableStateOf("") }
    // Deliberately not rememberSaveable, not in a route or persistent ViewModel/SavedStateHandle.
    var secret by remember { mutableStateOf("") }
    var explicitDeviceMove by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    DisposableEffect(Unit) { onDispose { secret = ""; account = ""; explicitDeviceMove = false } }
    fun submit() {
        val currentSecretMaxLength = if (company) LOCAL_CREDENTIAL_SECRET_MAX_LENGTH else runtime.dependencies.branchGateway.signInSecretMaxLength
        if (!configured || presentation.signingIn || !localSignInInputSupported(account, secret.length, currentSecretMaxLength)) return
        val input = secret.toCharArray()
        val replaceSessions = explicitDeviceMove
        secret = ""
        explicitDeviceMove = false
        // Local identifiers are exact/case-sensitive. Never trim or normalize another account.
        runtime.launchSignIn(scope, account, input, token, explicitDeviceMove = !company && replaceSessions)
    }
    Surface(Modifier.fillMaxSize(), color = CanvasBg) {
        Box(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            PosCard(
                modifier = Modifier.widthIn(max = 460.dp),
                padding = PaddingValues(28.dp),
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(14.dp)) {
                    PosIcon(
                        if (company) Glyph.SETTINGS else Glyph.PERSON,
                        tint = PrimaryEmerald,
                        modifier = Modifier.padding(12.dp).size(24.dp),
                    )
                }
                SectionHeading(
                    copy(if (company) Copy.COMPANY_SIGN_IN else Copy.BRANCH_SIGN_IN),
                    copy(if (company) Copy.COMPANY_AUTH_HELP else Copy.BRANCH_AUTH_HELP),
                )
                if (!configured) Notice(copy(Copy.AUTH_UNAVAILABLE), caution = true, code = "POS-ENT-012", screen = "entry.screens")
                OutlinedTextField(
                    value = account,
                    onValueChange = { if (it != account) { account = it; explicitDeviceMove = false } },
                    label = { Text(copy(Copy.ACCOUNT)) },
                    isError = account.length > LOCAL_CREDENTIAL_ACCOUNT_MAX_LENGTH,
                    enabled = configured && !presentation.signingIn,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
                )
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text(copy(Copy.PASSWORD)) },
                    isError = secret.length > secretMaxLength,
                    enabled = configured && !presentation.signingIn,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SIGN_IN_PASSWORD_INPUT),
                )
                if (account.length > LOCAL_CREDENTIAL_ACCOUNT_MAX_LENGTH || secret.length > secretMaxLength) {
                    Notice(copy(if (secretMaxLength == 1024) Copy.REMOTE_SIGN_IN_ENTRY_INVALID else Copy.CREDENTIAL_ENTRY_INVALID), caution = true, code = "POS-ENT-011", screen = "entry.screens")
                }
                presentation.signInFailure?.let { failure ->
                    Notice(
                        copy(
                            when (failure) {
                                SignInFailure.DENIED -> Copy.AUTH_DENIED
                                SignInFailure.RETRY_LATER -> Copy.LOCAL_RETRY_LATER
                                SignInFailure.NOT_CONFIGURED -> Copy.AUTH_UNAVAILABLE
                                SignInFailure.UNAVAILABLE -> Copy.AUTH_NETWORK
                                SignInFailure.DEVICE_MOVE_REQUIRED -> Copy.DEVICE_MOVE_REQUIRED
                                SignInFailure.SESSION_LIMIT -> Copy.SESSION_LIMIT
                                SignInFailure.AUTHENTICATION_UNRESOLVED -> Copy.AUTHENTICATION_UNRESOLVED
                                SignInFailure.STORAGE_UNCERTAIN -> Copy.LOCAL_STORAGE_UNCERTAIN
                            },
                        ),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        error = failure == SignInFailure.DENIED,
                        caution = failure != SignInFailure.DENIED, code = "POS-ENT-010", screen = "entry.screens")
                }
                if (!company && configured) {
                    ConfirmRow(copy(Copy.EXPLICIT_DEVICE_MOVE), explicitDeviceMove, !presentation.signingIn) {
                        explicitDeviceMove = it
                    }
                }
                Button(
                    onClick = ::submit,
                    enabled = configured && !presentation.signingIn && localSignInInputSupported(account, secret.length, secretMaxLength),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).touchTarget().testTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryEmerald,
                        contentColor = UkkeraLightTokens.brand.actionOn,
                        disabledContainerColor = DisabledSurface,
                        disabledContentColor = DisabledText,
                    ),
                ) {
                    if (presentation.signingIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        copy(if (presentation.signingIn) Copy.SIGNING_IN else Copy.SIGN_IN),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (!configured) {
                    HorizontalDivider(color = Outline)
                    if (onMasterServiceRequest != null && !company) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_setup_open_master_pos_en, Res.string.pos_setup_open_master_pos_ar),
                            onClick = { if (!runtime.closed && runtime.navigator.isCurrent(token)) onMasterServiceRequest() },
                            glyph = Glyph.BAG,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        )
                    }
                    if (onLocalSetupRequest != null && !company) {
                        Text(
                            posText(Res.string.pos_setup_connect_this_device_to_your_local_br_en, Res.string.pos_setup_connect_this_device_to_your_local_br_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                        if (onMasterServiceRequest != null) {
                            OutlinedButton(
                                onClick = { if (!runtime.closed && runtime.navigator.isCurrent(token)) onLocalSetupRequest() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).touchTarget(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                PosIcon(Glyph.SETTINGS, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(posText(Res.string.pos_setup_pair_this_pc_as_a_client_84eb53_en, Res.string.pos_setup_pair_this_pc_as_a_client_84eb53_ar), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_setup_open_device_setup_en, Res.string.pos_setup_open_device_setup_ar),
                                onClick = { if (!runtime.closed && runtime.navigator.isCurrent(token)) onLocalSetupRequest() },
                                glyph = Glyph.SETTINGS,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            )
                        }
                    } else {
                        Text(
                            posText(Res.string.pos_setup_ask_your_branch_owner_or_installer_t_en, Res.string.pos_setup_ask_your_branch_owner_or_installer_t_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (onBackToEntry != null) {
                                if (!runtime.closed && runtime.navigator.isCurrent(token)) {
                                    runtime.navigate(NavigationAction.Back, token)
                                    onBackToEntry()
                                }
                            } else {
                                runtime.navigate(NavigationAction.Back, token)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().touchTarget(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        PosIcon(Glyph.BACK, tint = TextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(copy(Copy.BACK), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!company) LockedClientCleanup(runtime, token, configured)
            }
        }
    }
}

@Composable
internal fun EnrollmentScreen(runtime: UkkeraRuntime, token: NavigationToken) {
    val presentation by runtime.presentation.collectAsState()
    val state = presentation.enrollment
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var account by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var approved by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { secret = ""; account = ""; displayName = ""; approved = false } }
    LaunchedEffect(runtime, token.rootGeneration, token.entryId) { runtime.loadEnrollmentStatus(token) }
    val status = state.status
    val available = status?.available == true && status.mode != LocalEnrollmentMode.DISABLED
    val editable = available && !state.busy && state.requestId == null && state.result != LocalEnrollmentResult.Created
    val supportsDisplayName = status?.supportsDisplayName == true
    fun submit() {
        if (!editable || !approved || !localEnrollmentInputSupported(account, displayName, secret.length, supportsDisplayName)) return
        val password = secret.toCharArray()
        secret = ""
        runtime.launchEnrollment(scope, account, displayName, password, approved, token)
    }
    Surface(Modifier.fillMaxSize(), color = CanvasBg) {
        Box(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            PosCard(
                modifier = Modifier.widthIn(max = 560.dp),
                padding = PaddingValues(26.dp),
            ) {
                SectionHeading(copy(Copy.ENROLLMENT_TITLE), copy(Copy.ENROLLMENT_HELP))
                if (state.busy) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PrimaryEmerald)
                        Text(copy(Copy.ENROLLMENT_BUSY), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                if (state.statusUnavailable) {
                    Notice(copy(Copy.AUTH_NETWORK), caution = true, code = "POS-ENT-009", screen = "entry.screens")
                    OutlinedButton(
                        onClick = { scope.launch { runtime.loadEnrollmentStatus(token) } },
                        enabled = !state.busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text(copy(Copy.REFRESH)) }
                }
                if (status != null) {
                    Notice(
                        copy(
                            when (status.mode) {
                                LocalEnrollmentMode.DISABLED -> Copy.ENROLLMENT_DISABLED
                                LocalEnrollmentMode.LOCAL_QUALIFICATION_ONLY -> Copy.ENROLLMENT_QUALIFICATION
                                LocalEnrollmentMode.OWNER_AUTHORIZED_LOCAL -> Copy.ENROLLMENT_OWNER_AUTHORIZED
                            },
                        ),
                        caution = true, code = "POS-ENT-008", screen = "entry.screens")
                    status.context?.let { Text(language.text(it), style = MaterialTheme.typography.bodyMedium, color = Muted) }
                    if (!available && status.mode != LocalEnrollmentMode.DISABLED) Notice(copy(Copy.ENROLLMENT_DISABLED), info = true)
                }
                state.requestId?.let { IdentifierText(copy(Copy.ENROLLMENT_REQUEST_ID), it.value) }
                when (val result = state.result) {
                    LocalEnrollmentResult.Created -> {
                        Notice(copy(Copy.ENROLLMENT_CREATED), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        PosPrimaryButton(
                            text = copy(Copy.BRANCH_SIGN_IN),
                            onClick = { runtime.openSignIn(company = false, token) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    LocalEnrollmentResult.Unresolved -> {
                        Notice(copy(Copy.ENROLLMENT_UNKNOWN), caution = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-ENT-006", screen = "entry.screens")
                        PosPrimaryButton(
                            text = copy(Copy.ENROLLMENT_RECOVER),
                            onClick = { scope.launch { runtime.recoverEnrollment(token) } },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is LocalEnrollmentResult.Rejected -> Notice(localProblem(result.problem), caution = true, code = "POS-ENT-005", screen = "entry.screens")
                    null -> Unit
                }
                if (available && state.requestId == null && state.result != LocalEnrollmentResult.Created) {
                    OutlinedTextField(
                        value = account,
                        onValueChange = { if (it != account) { account = it; approved = false } },
                        isError = account.length > LOCAL_CREDENTIAL_ACCOUNT_MAX_LENGTH,
                        enabled = editable,
                        label = { Text(copy(Copy.ACCOUNT)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
                    )
                    // A capability change must not hide a nonempty draft that the user must clear.
                    if (supportsDisplayName || displayName.isNotEmpty()) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { if (it != displayName) { displayName = it; approved = false } },
                            isError = displayName.length > LOCAL_CREDENTIAL_DISPLAY_NAME_MAX_LENGTH || !supportsDisplayName && displayName.isNotEmpty(),
                            enabled = editable,
                            label = { Text(copy(Copy.DISPLAY_NAME)) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
                        )
                    }
                    if (!supportsDisplayName) Notice(copy(Copy.ENROLLMENT_IDENTIFIER_ONLY))
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { if (it != secret) { secret = it; approved = false } },
                        isError = secret.length > LOCAL_CREDENTIAL_SECRET_MAX_LENGTH,
                        enabled = editable,
                        label = { Text(copy(Copy.PASSWORD)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    if (account.length > LOCAL_CREDENTIAL_ACCOUNT_MAX_LENGTH || secret.length > LOCAL_CREDENTIAL_SECRET_MAX_LENGTH ||
                        displayName.length > LOCAL_CREDENTIAL_DISPLAY_NAME_MAX_LENGTH || !supportsDisplayName && displayName.isNotEmpty()
                    ) {
                        Notice(copy(Copy.CREDENTIAL_ENTRY_INVALID), caution = true, code = "POS-ENT-004", screen = "entry.screens")
                    }
                    ConfirmRow(copy(Copy.ENROLLMENT_CONSENT), approved, editable) { approved = it }
                    PosPrimaryButton(
                        text = copy(Copy.ENROLLMENT_CREATE),
                        onClick = ::submit,
                        enabled = editable && approved &&
                            localEnrollmentInputSupported(account, displayName, secret.length, supportsDisplayName),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    )
                }
            }
        }
    }
}

/** Locked-screen data is limited to availability/counts, never previous actors or credentials. */
@Composable
private fun LockedClientCleanup(runtime: UkkeraRuntime, token: NavigationToken, configuredOverride: Boolean? = null) {
    val presentation by runtime.presentation.collectAsState()
    val branchConfiguredFlow = runtime.dependencies.branchGateway.configuredFlow
    val reactiveBranchConfigured = branchConfiguredFlow?.collectAsState()?.value
    val configured = configuredOverride ?: ((reactiveBranchConfigured ?: true) && runtime.dependencies.branchGateway.configured)
    val scope = rememberCoroutineScope()
    LaunchedEffect(runtime, token.rootGeneration, token.entryId, configured) {
        if (configured) runtime.loadCleanupStatus(token)
    }
    if (!configured) return
    val status = presentation.cleanupStatus
    val needsAction = presentation.cleanupNeedsAttention ||
        status?.authenticationUnresolved == true ||
        (status != null && !status.clear)
    if (!needsAction && !presentation.checkingCleanup) return
    if (presentation.cleanupNeedsAttention) Notice(copy(Copy.CLEANUP_ATTENTION), caution = true, code = "POS-ENT-003", screen = "entry.screens")
    if (status?.authenticationUnresolved == true) Notice(copy(Copy.AUTH_CLEANUP_UNRESOLVED), caution = true, code = "POS-ENT-002", screen = "entry.screens")
    if (needsAction) {
        OutlinedButton(
            onClick = { scope.launch { runtime.loadCleanupStatus(token, retry = true) } },
            enabled = !presentation.checkingCleanup && !presentation.signingIn,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().touchTarget(),
        ) {
            Text(copy(Copy.RETRY_SESSION_CLEANUP))
        }
    }
    if (presentation.checkingCleanup) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PrimaryEmerald)
}
