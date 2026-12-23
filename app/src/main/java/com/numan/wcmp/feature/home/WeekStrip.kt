package com.numan.wcmp.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.numan.wcmp.R
import com.numan.wcmp.feature.activity.DayTries
import com.numan.wcmp.feature.activity.dayName
import com.numan.wcmp.ui.components.CardEdge
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.NeonFill
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.NeonInk
import com.numan.wcmp.ui.theme.wcmpColors
import java.time.format.TextStyle
import java.util.Locale

/**
 * The last seven days, with a count on the days someone did not get in.
 *
 * @param usualTries how many earlier weeks had, when this one stands out.
 */
@Composable
fun WeekStrip(week: List<DayTries>, usualTries: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val total = week.sumOf { it.count }
    val busyDays = week.filter { it.count > 0 }
        .map { stringResource(R.string.home_week_day, dayName(it.day), it.count) }

    SectionTitle(stringResource(R.string.home_week))
    CardGroup(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 16.dp)
        ) {
            Text(
                if (total == 0) stringResource(R.string.home_week_none)
                else pluralStringResource(R.plurals.home_week_some, total, total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = CardEdge)
            )
            if (usualTries != null) {
                Text(
                    if (usualTries == 0) stringResource(R.string.home_week_unusual)
                    else stringResource(R.string.home_week_unusual_than, usualTries),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.wcmpColors.warning,
                    modifier = Modifier.padding(horizontal = CardEdge)
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardEdge - 8.dp)
                    .padding(top = 14.dp)
                    .clearAndSetSemantics {
                        if (busyDays.isNotEmpty()) contentDescription = busyDays.joinToString()
                    }
            ) {
                week.forEach { Day(it, isToday = it == week.last(), Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Day(tries: DayTries, isToday: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // Seven names have to fit side by side, so very large text gets one letter each
    val nameStyle = if (LocalDensity.current.fontScale > 1.3f) TextStyle.NARROW else TextStyle.SHORT
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FittedText(
            tries.day.dayOfWeek.getDisplayName(nameStyle, Locale.getDefault()),
            if (isToday) colors.onSurface else colors.onSurfaceVariant
        )
        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
            if (tries.count > 0) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(NeonFill),
                    contentAlignment = Alignment.Center
                ) {
                    FittedText(tries.count.toString(), NeonInk)
                }
            } else {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.outline)
                )
            }
        }
    }
}

@Composable
private fun FittedText(text: String, color: Color) {
    BasicText(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(color = color),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)
    )
}
