package com.numan.wcmp.feature.welcome

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.art.Backdrop
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.MaxContentWidth
import com.numan.wcmp.ui.theme.Ground
import com.numan.wcmp.ui.theme.Neon
import com.numan.wcmp.ui.theme.balanced
import kotlinx.coroutines.launch

/** What WCMP does, in four pages. Only things it really does belong here. */
private enum class Page(
    @StringRes val title: Int,
    @StringRes val body: Int,
    @DrawableRes val inPhone: Int?,
    @DrawableRes vararg val around: Int
) {
    LOCK(R.string.welcome_lock_title, R.string.welcome_lock_body, null, R.drawable.ic_eye, R.drawable.ic_fingerprint, R.drawable.ic_user_x),
    PHOTO(R.string.welcome_photo_title, R.string.welcome_photo_body, R.drawable.ic_person, R.drawable.ic_camera, R.drawable.ic_clock, R.drawable.ic_images),
    WATCH(R.string.welcome_watch_title, R.string.welcome_watch_body, R.drawable.ic_eye, R.drawable.ic_lock_open, R.drawable.ic_apps, R.drawable.ic_clock),
    PRIVATE(R.string.welcome_private_title, R.string.welcome_private_body, null, R.drawable.ic_wifi_off, R.drawable.ic_lock, R.drawable.ic_trash)
}

@Composable
fun WelcomeScreen(onDone: () -> Unit, modifier: Modifier = Modifier, startPage: Int = 0) {
    val pages = Page.entries
    val pager = rememberPagerState(startPage) { pages.size }
    val scope = rememberCoroutineScope()
    val isLast = pager.currentPage == pages.lastIndex

    BackHandler(enabled = pager.currentPage > 0) {
        scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
    }

    Backdrop(modifier, circuits = 0.4f) {
        Column(
            Modifier
                .align(Alignment.Center)
                .widthIn(max = MaxContentWidth)
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalPager(pager, Modifier.weight(1f)) { index -> WelcomePage(pages[index]) }
            Dots(pager.currentPage, pages.size)
            FilledButton(
                stringResource(if (isLast) R.string.welcome_start else R.string.welcome_next),
                onClick = {
                    if (isLast) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
            )
            // Keeps its place on the last page, so the button above does not jump
            Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                if (!isLast) {
                    TextButton(onClick = onDone) {
                        Text(
                            stringResource(R.string.welcome_skip),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomePage(page: Page) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Very large text needs the room more than the picture does
        val showsPicture = maxHeight > 380.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp)
                // Fixed from the top, so the picture stays put from page to page
                .padding(top = ((maxHeight - 500.dp) * 0.6f).coerceAtLeast(20.dp), bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (showsPicture) Picture(page)
            Text(
                stringResource(page.title),
                style = MaterialTheme.typography.displaySmall.balanced,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(page.body),
                style = MaterialTheme.typography.bodyLarge.balanced,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** A phone, or just the shield, with what the page is about floating around it. */
@Composable
private fun Picture(page: Page) {
    Box(
        Modifier
            .padding(bottom = 16.dp)
            .size(width = 290.dp, height = 270.dp),
        contentAlignment = Alignment.Center
    ) {
        if (page == Page.PRIVATE) {
            Shield(Modifier.size(width = 262.dp, height = 240.dp))
        } else {
            Phone(page.inPhone)
        }
        val places = listOf(BiasAlignment(-1f, -0.45f), BiasAlignment(1f, -0.7f), BiasAlignment(0.95f, 0.6f))
        page.around.forEachIndexed { index, icon -> Floating(icon, Modifier.align(places[index])) }
    }
}

@Composable
private fun Phone(icon: Int?) {
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        Modifier
            .rotate(-8f)
            .size(width = 132.dp, height = 248.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF12301D), Ground)))
            .border(2.5.dp, Brush.linearGradient(listOf(Color(0xFFE7EFEA), Color(0xFF3C4A42), Neon)), shape),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            Modifier
                .padding(top = 10.dp)
                .size(width = 38.dp, height = 8.dp)
                .clip(CircleShape)
                .background(Color.Black)
        )
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = Neon,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(76.dp)
            )
        }
    }
    if (icon == null) Shield(Modifier.size(width = 218.dp, height = 200.dp))
}

@Composable
private fun Floating(icon: Int, modifier: Modifier) {
    Box(
        modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(Color(0xFF0B1F12))
            .border(1.2.dp, Neon.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Neon, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun Dots(current: Int, count: Int) {
    val description = stringResource(R.string.welcome_page, current + 1, count)
    Row(
        Modifier
            .padding(vertical = 22.dp)
            .clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(count) { index ->
            Box(
                Modifier
                    .size(width = if (index == current) 22.dp else 8.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(if (index == current) Neon else MaterialTheme.colorScheme.outline)
            )
        }
    }
}
