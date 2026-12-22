package com.numan.wcmp.feature.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import com.numan.wcmp.feature.protectedapps.model.ProtectedAppCategory
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.Choice
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.ScreenTitle
import com.numan.wcmp.ui.components.SwitchRow

enum class AppsFilter { ALL, LOCKED, SUGGESTED }

private const val ANDROID_SETTINGS = "com.android.settings"

private val suggestedCategories = setOf(
    ProtectedAppCategory.COMMUNICATION,
    ProtectedAppCategory.SOCIAL,
    ProtectedAppCategory.FINANCE,
    ProtectedAppCategory.PRIVACY,
    ProtectedAppCategory.FILES
)

internal fun filterApps(apps: List<ProtectedApp>, filter: AppsFilter, query: String): List<ProtectedApp> {
    val words = query.trim()
    return apps.filter { app ->
        val inFilter = when (filter) {
            AppsFilter.ALL -> true
            AppsFilter.LOCKED -> app.isProtected
            AppsFilter.SUGGESTED -> app.category in suggestedCategories || app.packageName == ANDROID_SETTINGS
        }
        inFilter && (words.isEmpty() || app.name.contains(words, ignoreCase = true))
    }
}

@Composable
fun AppsScreen(
    state: AppsUiState,
    onSetLocked: (packageName: String, locked: Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppsFilter.ALL) }
    val haptics = LocalHapticFeedback.current

    val apps = state.apps.orEmpty()
    val shown = remember(apps, filter, query) { filterApps(apps, filter, query) }
    val lockedCount = remember(apps) { apps.count { it.isProtected } }
    val settingsApp = remember(apps) { apps.firstOrNull { it.packageName == ANDROID_SETTINGS } }

    fun setLocked(packageName: String, locked: Boolean) {
        haptics.performHapticFeedback(
            if (locked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff
        )
        onSetLocked(packageName, locked)
    }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "title") { ScreenTitle(stringResource(R.string.tab_apps)) }
        stickyHeader(key = "search") {
            // Stays in reach while the list scrolls under it
            Box(Modifier.background(MaterialTheme.colorScheme.background).padding(vertical = 6.dp)) {
                SearchField(query, onChange = { query = it })
            }
        }
        item(key = "filters") {
            FlowRow(
                Modifier.padding(start = ScreenEdge, end = ScreenEdge, top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Choice(stringResource(R.string.apps_all), filter == AppsFilter.ALL) { filter = AppsFilter.ALL }
                Choice(stringResource(R.string.apps_locked, lockedCount), filter == AppsFilter.LOCKED) {
                    filter = AppsFilter.LOCKED
                }
                Choice(stringResource(R.string.apps_suggested), filter == AppsFilter.SUGGESTED) {
                    filter = AppsFilter.SUGGESTED
                }
            }
        }
        // Whoever can open Android settings can switch WCMP off there
        if (settingsApp?.isProtected == false && lockedCount > 0 && query.isBlank()) {
            item(key = "lock-settings") {
                LockSettingsTip(onLock = { setLocked(ANDROID_SETTINGS, true) })
            }
        }
        when {
            state.couldNotLoad -> item {
                Message(stringResource(R.string.apps_error_title), stringResource(R.string.apps_error_body)) {
                    FilledButton(stringResource(R.string.try_again), onRetry)
                }
            }
            state.apps == null -> item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }
            shown.isEmpty() -> item {
                if (query.isNotBlank()) {
                    Message(
                        stringResource(R.string.apps_no_match_title, query.trim()),
                        stringResource(R.string.apps_no_match_body)
                    )
                } else {
                    Message(
                        stringResource(R.string.apps_none_locked_title),
                        stringResource(R.string.apps_none_locked_body)
                    )
                }
            }
        }
        items(shown, key = { it.packageName }) { app ->
            // One card, although each line is drawn on its own
            val top = if (app == shown.first()) 18.dp else 0.dp
            val bottom = if (app == shown.last()) 18.dp else 0.dp
            Column(
                Modifier
                    .animateItem()
                    .padding(horizontal = ScreenEdge)
                    .clip(RoundedCornerShape(top, top, bottom, bottom))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                SwitchRow(
                    title = app.name,
                    subtitle = if (app.packageName == state.phoneApp) stringResource(R.string.apps_phone_warning) else null,
                    checked = app.isProtected,
                    onCheckedChange = { setLocked(app.packageName, it) },
                    leading = { AppIcon(app.packageName) }
                )
                if (app != shown.last()) RowDivider()
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.apps_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search))
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenEdge)
    )
}

@Composable
private fun LockSettingsTip(onLock: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ScreenEdge, end = ScreenEdge, bottom = 16.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), MaterialTheme.shapes.large)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(stringResource(R.string.lock_settings_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.lock_settings_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledButton(
            stringResource(R.string.lock_settings_action),
            onLock,
            Modifier.padding(top = 10.dp)
        )
    }
}

@Composable
private fun Message(title: String, body: String, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenEdge, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (action != null) Box(Modifier.padding(top = 12.dp)) { action() }
    }
}
