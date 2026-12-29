package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

public enum class ProblemSeverity { WARNING, ERROR }

public object PosProblemRegistry {
    private val presentationCode = Regex("POS-[A-Z]{2,8}-[0-9]{3}")
    private val screenName = Regex("[a-zA-Z][a-zA-Z0-9_.-]*")

    public fun valid(code: String, screen: String): Boolean =
        presentationCode.matches(code) && screenName.matches(screen)
}

public data class PosProblem(
    val code: String,
    val screen: String,
    val severity: ProblemSeverity,
    val message: String,
) {
    init { require(PosProblemRegistry.valid(code, screen)) }
}

@Composable
public fun PosProblemBanner(problem: PosProblem, modifier: Modifier = Modifier) {
    Notice(
        text = problem.message,
        modifier = modifier,
        caution = problem.severity == ProblemSeverity.WARNING,
        error = problem.severity == ProblemSeverity.ERROR,
        code = problem.code,
        screen = problem.screen,
    )
}

@Composable
public fun PosInfoBanner(text: String, modifier: Modifier = Modifier) {
    Notice(text, modifier, info = true)
}

/**
 * Slim, non-blocking strip below the top bar. It never covers or disables the current screen.
 * Pass a [problem] for a fault (coded, amber/red, reported); leave it null for calm status.
 */
@Composable
public fun PosStatusStrip(
    text: String,
    modifier: Modifier = Modifier,
    problem: PosProblem? = null,
    busy: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val status = LocalUkkeraTokens.current.status
    val tone = when (problem?.severity) {
        ProblemSeverity.ERROR -> status.danger
        ProblemSeverity.WARNING -> status.warning
        null -> status.info
    }
    if (problem != null) {
        PosProblemTelemetry(problem)
    }
    Surface(color = tone.surface, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = tone.text)
            else PosIcon(if (problem == null) Glyph.INFO else Glyph.WARNING, tint = tone.text, modifier = Modifier.size(16.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = tone.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (problem != null) {
                Text("[${problem.code}]", style = MaterialTheme.typography.labelSmall, color = tone.text)
            }
            actions()
        }
    }
}

/** Telemetry for a problem drawn by a custom layout, such as a checklist row. */
@Composable
public fun PosProblemTelemetry(problem: PosProblem) {
    NoticeTelemetry(problem.code, if (problem.severity == ProblemSeverity.ERROR) "ERROR" else "WARN", problem.screen)
}
