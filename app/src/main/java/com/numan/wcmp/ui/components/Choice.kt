package com.numan.wcmp.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.theme.NeonInk

/** One of a few choices, only one of which is on. */
@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Pill(
    text, selected,
    modifier
        .minimumInteractiveComponentSize()
        .clip(CircleShape)
        .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
)

/** Something that is either on or off, beside others that don't depend on it. */
@Composable
fun OnOffChoice(text: String, isOn: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) = Pill(
    text, isOn,
    modifier
        .minimumInteractiveComponentSize()
        .clip(CircleShape)
        .toggleable(value = isOn, role = Role.Checkbox, onValueChange = onChange)
)

/** Opens something, such as a saved search. [mark] says in a word or two why to look. */
@Composable
fun LinkChoice(
    text: String,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    mark: String? = null,
    onClick: () -> Unit
) = Pill(
    text, isChosen = false,
    modifier
        .minimumInteractiveComponentSize()
        .clip(CircleShape)
        .clickable(role = Role.Button, onClick = onClick),
    leadingIcon = icon,
    mark = mark
)

/** A choice with more options than fit side by side. Shows [label] until one of them is picked. */
@Composable
fun <T : Any> ListChoice(
    label: String,
    picked: T?,
    options: List<T>,
    nameOf: @Composable (T) -> String,
    /** What the choice that takes the others away is called. */
    any: String,
    onPick: (T?) -> Unit,
    modifier: Modifier = Modifier,
    longNameOf: @Composable (T) -> String = nameOf
) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        Pill(
            if (picked == null) label else nameOf(picked), picked != null,
            Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(role = Role.DropdownList) { isOpen = true },
            trailingIcon = R.drawable.ic_chevron_down
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            (listOf(null) + options).forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            if (option == null) any else longNameOf(option),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    trailingIcon = if (option != picked) null else {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                    },
                    onClick = {
                        isOpen = false
                        onPick(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun Pill(
    text: String,
    isChosen: Boolean,
    modifier: Modifier,
    @DrawableRes leadingIcon: Int? = null,
    @DrawableRes trailingIcon: Int? = null,
    mark: String? = null
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (isChosen) NeonInk else MaterialTheme.colorScheme.onSurface,
        border = if (isChosen) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            Modifier
                .then(if (isChosen) Modifier.background(NeonFill) else Modifier)
                .heightIn(min = 40.dp)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leadingIcon?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(16.dp)) }
            Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium)
            mark?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            trailingIcon?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(16.dp)) }
        }
    }
}
