package com.numan.wcmp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.numan.wcmp.R
import com.numan.wcmp.ui.components.MaxContentWidth
import com.numan.wcmp.ui.theme.wcmpColors

/** Tabs along the bottom on a phone, down the side on anything wider. */
@Composable
fun TabScaffold(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    newInActivity: Int = 0,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { if (!isWide) BottomTabs(selected, onSelect, newInActivity) },
            snackbarHost = { SnackbarHost(snackbar) { Message(it) } }
        ) { padding ->
            Row(Modifier.fillMaxSize()) {
                if (isWide) SideTabs(selected, onSelect, newInActivity)
                Box(
                    Modifier
                        .weight(1f)
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(Modifier.widthIn(max = MaxContentWidth)) { content() }
                }
            }
        }
    }
}

@Composable
private fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit, newInActivity: Int) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, if (tab == Tab.ACTIVITY && tab != selected) newInActivity else 0) },
                label = { TabLabel(tab) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun SideTabs(selected: Tab, onSelect: (Tab) -> Unit, newInActivity: Int) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
    ) {
        Tab.entries.forEach { tab ->
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, if (tab == Tab.ACTIVITY && tab != selected) newInActivity else 0) },
                label = { TabLabel(tab) },
                modifier = Modifier.padding(vertical = 4.dp),
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun TabLabel(tab: Tab) {
    // Four names have to fit side by side, so with very large text they shrink instead of being cut off
    BasicText(
        text = stringResource(tab.label),
        style = MaterialTheme.typography.labelMedium.copy(color = LocalContentColor.current),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)
    )
}

@Composable
private fun TabIcon(tab: Tab, newCount: Int) {
    val icon = @Composable { Icon(painterResource(tab.icon), contentDescription = null) }
    if (newCount == 0) return icon()
    val description = pluralStringResource(R.plurals.activity_new_count, newCount, newCount)
    BadgedBox(
        badge = {
            Badge(
                containerColor = MaterialTheme.wcmpColors.bad,
                contentColor = MaterialTheme.colorScheme.onError,
                // Beside the icon, not on top of it
                modifier = Modifier
                    .offset(x = 8.dp, y = (-3).dp)
                    .clearAndSetSemantics { contentDescription = description }
            ) {
                // Keeps its size with large text, or it would be cut off. Home says the same in words.
                val size = with(LocalDensity.current) { 12.dp.toSp() }
                Text(if (newCount > 99) "99+" else newCount.toString(), fontSize = size, lineHeight = size)
            }
        }
    ) { icon() }
}

@Composable
private fun Message(data: SnackbarData) {
    Snackbar(
        modifier = Modifier.padding(12.dp),
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        action = data.visuals.actionLabel?.let { label ->
            {
                TextButton(onClick = data::performAction) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.inversePrimary
                    )
                }
            }
        }
    ) { Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium) }
}
