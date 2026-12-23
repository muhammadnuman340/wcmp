package com.numan.wcmp.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.numan.wcmp.R
import com.numan.wcmp.ui.components.NeonFill

/** The day from midnight to midnight, with a bar for each hour that something happened in. */
@Composable
fun HourStrip(facts: SearchFacts, modifier: Modifier = Modifier) {
    val most = facts.byHour.max()
    val inWords = facts.byHour.mapIndexedNotNull { hour, count ->
        if (count == 0) null else stringResource(R.string.search_app_count, clockAt(hour), count)
    }.joinToString(", ")

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        facts.busiestFrom?.let {
            Text(
                stringResource(R.string.search_busiest, clockAt(it), clockAt(it + SearchFacts.BUSY_HOURS)),
                style = MaterialTheme.typography.titleMedium
            )
        }
        Column(Modifier.clearAndSetSemantics { contentDescription = inWords }) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                facts.byHour.forEach { count ->
                    val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                    Box(
                        if (count == 0) {
                            Modifier.weight(1f).height(2.dp).background(MaterialTheme.colorScheme.outline)
                        } else {
                            // Even the smallest one can be seen
                            val part = 0.15f + 0.85f * count / most
                            Modifier.weight(1f).fillMaxHeight(part).clip(shape).background(NeonFill)
                        }
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                (0 until SearchFacts.HOURS_IN_DAY step 6).forEach { hour ->
                    BasicText(
                        clockAt(hour),
                        Modifier.weight(1f).padding(end = 4.dp),
                        style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)
                    )
                }
            }
        }
    }
}
