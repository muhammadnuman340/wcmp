package com.numan.wcmp.feature.health

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.numan.wcmp.R
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.PhotoFault
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.clock
import com.numan.wcmp.feature.activity.day
import com.numan.wcmp.feature.activity.dayName
import com.numan.wcmp.feature.activity.title
import com.numan.wcmp.ui.components.CardEdge
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.RowIcon
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.wcmpColors

/** More than this is a list for Activity, not for here. */
private const val MAX_BROKEN_SHOWN = 5

/**
 * What the phone says about itself and about WCMP, with a way to change each thing. There is no score:
 * WCMP can't see everything, and a number would claim that it can.
 */
@Composable
fun HealthScreen(
    /** Null for the moment it takes to read the phone. */
    state: HealthState?,
    onRefresh: () -> Unit,
    onFix: (HealthTopic) -> Unit,
    onOpenAttempt: (Attempt) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState()
) {
    LifecycleResumeEffect(Unit) {
        onRefresh()
        onPauseOrDispose { }
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(bottom = 32.dp)
    ) {
        Row(Modifier.padding(start = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.back))
            }
            Text(stringResource(R.string.health_title), style = MaterialTheme.typography.titleMedium)
        }
        if (state == null) return@Column

        val toLookAt = state.toLookAt()
        Text(
            text = if (toLookAt.isEmpty()) stringResource(R.string.health_nothing)
            else pluralStringResource(R.plurals.health_to_look_at, toLookAt.size, toLookAt.size),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .padding(horizontal = ScreenEdge, vertical = 8.dp)
                .semantics { heading() }
        )
        Text(
            text = stringResource(R.string.health_limits),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = ScreenEdge)
                .padding(bottom = 16.dp)
        )
        if (toLookAt.isNotEmpty()) Lines(toLookAt, state, onFix, onOpenAttempt)

        HealthSection.entries.forEach { section ->
            val lines = state.others(section)
            if (lines.isEmpty()) return@forEach
            SectionTitle(
                stringResource(
                    when (section) {
                        HealthSection.LOCKING -> R.string.health_locking
                        HealthSection.RECORDS -> R.string.health_records
                        HealthSection.PHONE -> R.string.health_phone
                        HealthSection.OTHER_APPS -> R.string.health_other_apps
                    }
                )
            )
            if (section == HealthSection.OTHER_APPS) {
                Text(
                    text = stringResource(R.string.health_other_apps_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = ScreenEdge)
                        .padding(bottom = 12.dp)
                )
            }
            Lines(lines, state, onFix, onOpenAttempt)
        }
    }
}

/** The way in, on Home and in Settings. */
@Composable
fun HealthRow(onClick: () -> Unit) = InfoRow(
    leading = { IconTile(R.drawable.ic_shield_check, size = 40.dp, tint = MaterialTheme.wcmpColors.good) },
    title = stringResource(R.string.health_title),
    subtitle = stringResource(R.string.health_entry_body),
    onClick = onClick
)

@Composable
private fun Lines(
    topics: List<HealthTopic>,
    state: HealthState,
    onFix: (HealthTopic) -> Unit,
    onOpenAttempt: (Attempt) -> Unit
) = CardGroup {
    topics.forEachIndexed { index, topic ->
        if (index > 0) RowDivider()
        Line(topic, state, onFix)
        if (topic == HealthTopic.SAVED_PHOTOS) BrokenPhotos(state, onOpenAttempt)
    }
}

@Composable
private fun Line(topic: HealthTopic, state: HealthState, onFix: (HealthTopic) -> Unit) {
    val colors = MaterialTheme.wcmpColors
    val level = state.levelOf(topic) ?: return
    val text = state.textOf(topic)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (text.action != null) Modifier.clickable(role = Role.Button) { onFix(topic) }
                else Modifier.semantics(mergeDescendants = true) {}
            )
            // It changes while the photos are being checked
            .then(
                if (topic != HealthTopic.SAVED_PHOTOS) Modifier
                else Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            .heightIn(min = 64.dp)
            .padding(horizontal = CardEdge, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = if (text.body == null) Alignment.CenterVertically else Alignment.Top
    ) {
        IconTile(
            icon = topic.icon(),
            size = 40.dp,
            tint = when (level) {
                HealthLevel.GOOD -> colors.good
                HealthLevel.LOOK -> colors.warning
                HealthLevel.FACT -> colors.info
            }
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text.title, style = MaterialTheme.typography.titleMedium)
            if (text.body != null) {
                Text(
                    text.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (text.action != null) {
                Text(
                    text.action,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        if (level == HealthLevel.GOOD) RowIcon(R.drawable.ic_check, tint = colors.good)
    }
}

/** Which entries have a photo that doesn't open, and why. */
@Composable
private fun BrokenPhotos(state: HealthState, onOpenAttempt: (Attempt) -> Unit) {
    val faults = (state.photoCheck as? PhotoCheck.Done)?.faults ?: return
    val broken = state.brokenPhotos
    broken.take(MAX_BROKEN_SHOWN).forEach { attempt ->
        RowDivider()
        InfoRow(
            title = attempt.title(),
            subtitle = stringResource(R.string.day_and_time, dayName(attempt.day()), attempt.clock()) + "\n" +
                stringResource(
                    when (faults[attempt.photoId]) {
                        PhotoFault.MISSING -> R.string.health_photo_missing
                        PhotoFault.NO_KEY -> R.string.health_photo_no_key
                        PhotoFault.DAMAGED, null -> R.string.health_photo_damaged
                    }
                ),
            leading = { IconTile(R.drawable.ic_image_off, size = 40.dp, tint = MaterialTheme.wcmpColors.bad) },
            onClick = { onOpenAttempt(attempt) }
        )
    }
    val more = broken.size - MAX_BROKEN_SHOWN
    if (more > 0) {
        RowDivider()
        InfoRow(title = pluralStringResource(R.plurals.health_photos_more, more, more))
    }
}
