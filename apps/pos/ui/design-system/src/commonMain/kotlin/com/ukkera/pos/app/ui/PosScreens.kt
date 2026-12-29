package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
public fun PosScreen(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeading(title)
        content()
    }
}

@Composable
public fun PosTopBar(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    PosTopAppBar(title, actions = actions)
}

@Composable
public fun PosNavigationSidebar(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(248.dp).fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

@Composable
public fun PosNavigationRail(content: @Composable ColumnScope.() -> Unit) {
    NavigationRail(content = content)
}

@Composable
public fun PosBottomNavigation(content: @Composable RowScope.() -> Unit) {
    NavigationBar(content = content)
}

@Composable
public fun PosDestinationRow(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium, color = LocalUkkeraTokens.current.surface.card) {
        Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
public fun PosSectionHeading(title: String, subtitle: String? = null) {
    SectionHeading(title, subtitle)
}

@Composable
public fun PosRecordRow(title: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
public fun PosMetric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
public fun PosTextField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text, enabled: Boolean = true) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, enabled = enabled,
        singleLine = true, modifier = modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

@Composable
public fun PosMoneyField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    PosTextField(value, label, onChange, modifier, KeyboardType.Decimal)
}

@Composable
public fun PosSearchField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    PosTextField(value, label, onChange, modifier)
}

@Composable
public fun PosDestructiveButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val danger = LocalUkkeraTokens.current.status.danger
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = danger.action, contentColor = danger.on)) { Text(text) }
}

@Composable
public fun PosIconButton(glyph: Glyph, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { PosIcon(glyph, description = description) }
}

@Composable
public fun PosStatusBadge(text: String) { StatusPill(text, info = true) }

@Composable
public fun PosLoadingState(modifier: Modifier = Modifier) {
    LinearProgressIndicator(modifier.fillMaxWidth())
}

@Composable
public fun PosConfirmationDialog(title: String, message: String, confirm: String, cancel: String,
    onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { PosPrimaryButton(confirm, onConfirm) },
        dismissButton = { PosSecondaryButton(cancel, onDismiss) })
}

@Composable
public fun PosBottomActionBar(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
public fun PosStepIndicator(steps: List<String>, step: Int) {
    PosWizardStepper(steps, step)
}
