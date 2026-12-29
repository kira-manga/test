package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.Res
import com.ukkera.pos.app.resources.pos_admin_prepared_ar
import com.ukkera.pos.app.resources.pos_admin_prepared_en
import com.ukkera.pos.app.resources.pos_admin_signing_completed_ar
import com.ukkera.pos.app.resources.pos_admin_signing_completed_en
import com.ukkera.pos.app.resources.pos_admin_signing_outcome_uncertain_ar
import com.ukkera.pos.app.resources.pos_admin_signing_outcome_uncertain_en
import com.ukkera.pos.security.CompanyBusinessPublicationPhase

internal fun CompanyBusinessPublicationPhase.authoringLabel(): LocalText = when (this) {
    CompanyBusinessPublicationPhase.PREPARED -> posLocalText(Res.string.pos_admin_prepared_en, Res.string.pos_admin_prepared_ar)
    CompanyBusinessPublicationPhase.SIGNING_INTENT -> posLocalText(Res.string.pos_admin_signing_outcome_uncertain_en, Res.string.pos_admin_signing_outcome_uncertain_ar)
    CompanyBusinessPublicationPhase.COMPLETED -> posLocalText(Res.string.pos_admin_signing_completed_en, Res.string.pos_admin_signing_completed_ar)
}

internal enum class PublicationStatusState { Idle, Loading, Ready, Blocked, Failed }

internal fun publicationStatusState(
    denied: Boolean, requested: Boolean, loaded: Boolean, busy: Boolean,
): PublicationStatusState = when {
    denied -> PublicationStatusState.Blocked
    loaded -> PublicationStatusState.Ready
    busy -> PublicationStatusState.Loading
    requested -> PublicationStatusState.Failed
    else -> PublicationStatusState.Idle
}

/** The entry work host owns the actual single-flight job and clears it on attachment retirement. */
@Composable
internal fun PublicationCardWorkHost.LoadPublicationStatus(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    identity: Any?,
    cardKey: String,
    parentReady: Boolean,
    denied: Boolean,
    requested: Boolean,
    loaded: Boolean,
    working: Boolean,
    read: () -> Unit,
): PublicationStatusState {
    val phase = publicationStatusState(denied, requested, loaded, working)
    val latestRead = rememberUpdatedState(read)
    LaunchedEffect(this, identity, cardKey, token.structuralRevision, parentReady, phase, working) {
        if (phase == PublicationStatusState.Idle && parentReady && !working &&
            !isWorkingNow(cardKey) && runtime.navigator.isStructurallyCurrent(token)
        ) latestRead.value()
    }
    return phase
}
