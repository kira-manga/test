package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

/** No business gateway, pending-result read or private editor is acquired by this status view. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSessionAccessScreen(runtime: UkkeraRuntime, token: NavigationToken) {
    val presentation by runtime.presentation.collectAsState()
    val mode = presentation.display?.workspaceMode
    val heading = when (mode) {
        LocalSessionWorkspaceMode.AUTHENTICATION_ONLY -> copy(Copy.AUTHENTICATION_ONLY)
        null, LocalSessionWorkspaceMode.POLICY_FILTERED -> copy(Copy.SESSION_ACCESS)
        else -> posText(Res.string.pos_ops_restricted_station_title_en, Res.string.pos_ops_restricted_station_title_ar)
    }
    val body = when (mode) {
        LocalSessionWorkspaceMode.AUTHENTICATION_ONLY -> copy(Copy.AUTHENTICATION_ONLY_BODY)
        null, LocalSessionWorkspaceMode.POLICY_FILTERED -> copy(Copy.SESSION_ACCESS_BODY)
        else -> posText(Res.string.pos_ops_restricted_station_body_en, Res.string.pos_ops_restricted_station_body_ar)
    }
    Box(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PosEmptyState(
                glyph = Glyph.LOCK,
                title = heading,
                subtitle = copy(Copy.SESSION_ACCESS_RECOVERY),
            )
            Notice(
                body,
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                code = "POS-OPS-023",
                screen = "session.access.screen",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PosPrimaryButton(
                    text = copy(Copy.RENEW_SESSION),
                    onClick = { runtime.refreshLocalSession(token) },
                    enabled = !presentation.refreshingSession,
                    glyph = Glyph.REFRESH,
                )
                PosSecondaryButton(
                    text = copy(Copy.SIGN_OUT),
                    onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token) },
                    glyph = Glyph.EXIT,
                )
            }
        }
    }
}
