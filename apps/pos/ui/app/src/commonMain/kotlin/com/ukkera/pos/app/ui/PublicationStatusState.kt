package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.NavigationToken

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
