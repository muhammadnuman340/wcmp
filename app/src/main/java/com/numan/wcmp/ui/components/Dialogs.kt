package com.numan.wcmp.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.numan.wcmp.R

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = stringResource(R.string.cancel),
    confirmColor: Color = MaterialTheme.colorScheme.error,
    closeOnOutsideTap: Boolean = true
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = closeOnOutsideTap,
            dismissOnClickOutside = closeOnOutsideTap
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { ScrollingText(body) },
        confirmButton = { DialogButton(confirm, onConfirm, confirmColor) },
        dismissButton = { DialogButton(dismiss, onDismiss) }
    )
}

@Composable
fun TextDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { ScrollingText(body) },
        confirmButton = { DialogButton(stringResource(R.string.close), onDismiss) }
    )
}

/**
 * Google Play requires this before sending someone to Accessibility settings.
 * Tapping outside or pressing back does nothing, so neither can count as agreeing.
 */
@Composable
fun AccessibilityDisclosureDialog(onAgree: () -> Unit, onDecline: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.accessibility_disclosure_title),
        body = stringResource(R.string.accessibility_disclosure_body),
        confirm = stringResource(R.string.accessibility_disclosure_agree),
        dismiss = stringResource(R.string.accessibility_disclosure_decline),
        confirmColor = MaterialTheme.colorScheme.onSurface,
        closeOnOutsideTap = false,
        onConfirm = onAgree,
        onDismiss = onDecline
    )
}

@Composable
private fun DialogButton(
    text: String,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    TextButton(onClick = onClick) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun ScrollingText(text: String) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
