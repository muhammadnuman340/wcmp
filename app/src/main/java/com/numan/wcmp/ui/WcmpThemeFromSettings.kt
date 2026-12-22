package com.numan.wcmp.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.ui.theme.ThemeChoice
import com.numan.wcmp.ui.theme.WcmpTheme
import kotlinx.coroutines.flow.map

/**
 * Applies the look chosen in Settings. Lock screens and the welcome are [alwaysDark].
 * Draws nothing until it is known, to avoid a flash of the wrong one.
 */
@Composable
fun WcmpThemeFromSettings(alwaysDark: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val choice by remember {
        WcmpRepositoryProvider.getSecurityRepository(context).theme.map { ThemeChoice.fromKey(it) }
    }.collectAsStateWithLifecycle(null)

    val isDark = when (choice ?: return) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    WcmpTheme(isDark || alwaysDark, content)
}
