package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.ukkera.pos.app.UkkeraRuntime

/**
 * Makes the platform Back (Android gesture/button, iOS edge swipe, desktop Escape) do exactly what
 * the visible Back control does. A screen registers it beside that control, so hosts do not keep a
 * second copy of the rules. A null [back] leaves platform Back to the enclosing screen or host.
 */
@Composable
internal fun PosBackHandler(back: (() -> Unit)?) {
    val current by rememberUpdatedState(back)
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = back != null,
        onBackCompleted = { current?.invoke() },
    )
}

/**
 * Back for something opened inside a workspace destination (a record, an employee, a form): it
 * closes that first instead of leaving the destination. An open leave question is answered first.
 */
@Composable
internal fun WorkspaceBackHandler(runtime: UkkeraRuntime, enabled: Boolean, back: () -> Unit) {
    PosBackHandler(
        if (enabled) {
            {
                val question = runtime.navigator.state.value.confirmation
                if (question != null) runtime.cancelLeave(question.id) else back()
            }
        } else null,
    )
}

/**
 * Sends the header arrow and the Escape key through the same path as the platform Back, so every
 * Back input agrees. The returned action is null only when the host supplies no Back dispatcher.
 */
@Composable
internal fun rememberPlatformBack(): (() -> Unit)? {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return null
    val input = remember(dispatcher) { DirectNavigationEventInput() }
    DisposableEffect(dispatcher, input) {
        dispatcher.addInput(input)
        onDispose { dispatcher.removeInput(input) }
    }
    return remember(input) { { input.backCompleted() } }
}
