package com.numan.wcmp.feature.privacy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.numan.wcmp.R

/**
 * Prominent disclosure required by Google Play before sending the user to Accessibility settings.
 * Back and outside taps are disabled so that leaving the dialog is never taken as consent.
 */
@Composable
fun AccessibilityDisclosureDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDecline,
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        title = { Text(stringResource(R.string.accessibility_disclosure_title)) },
        text = { ScrollingText(stringResource(R.string.accessibility_disclosure_body)) },
        confirmButton = {
            TextButton(onClick = onAgree) { Text(stringResource(R.string.accessibility_disclosure_agree)) }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text(stringResource(R.string.accessibility_disclosure_decline)) }
        }
    )
}

@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.privacy_policy_title)) },
        text = { ScrollingText(stringResource(R.string.privacy_policy_body)) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
private fun ScrollingText(text: String) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}
