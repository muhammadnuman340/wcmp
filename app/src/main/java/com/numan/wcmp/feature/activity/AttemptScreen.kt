package com.numan.wcmp.feature.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.CardEdge
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.FullPhoto
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.PhotoResult
import com.numan.wcmp.ui.components.problem
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.rememberPhoto
import com.numan.wcmp.ui.theme.wcmpColors

@Composable
fun AttemptScreen(
    attempt: Attempt,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onOpenPhoto: () -> Unit,
    onSaveCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    var askToDelete by rememberSaveable { mutableStateOf(false) }
    var askToSave by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
            Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.back))
        }
        Text(
            text = attempt.title(),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .padding(horizontal = ScreenEdge, vertical = 8.dp)
                .semantics { heading() }
        )
        if (attempt.photoId != null) {
            Photo(attempt.photoId, onOpenPhoto, Modifier.padding(horizontal = ScreenEdge, vertical = 14.dp))
        } else if (attempt.isSuspicious) {
            Text(
                text = stringResource(
                    // The first wrong try at the phone's lock has no photo and no problem
                    if (attempt.phoneLock != null && attempt.photoProblem == null) R.string.no_photo_first_try
                    else attempt.photoProblem.explanation()
                ),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = ScreenEdge, vertical = 20.dp)
            )
        }
        CardGroup {
            if (attempt.packageName != null) {
                Detail(stringResource(R.string.detail_app), attempt.appName ?: attempt.packageName) {
                    AppIcon(attempt.packageName, size = 40.dp)
                }
                RowDivider()
            }
            Detail(
                stringResource(R.string.detail_when),
                stringResource(R.string.day_and_time, dayName(attempt.day()), attempt.clock())
            ) { IconTile(R.drawable.ic_clock, size = 40.dp, tint = MaterialTheme.wcmpColors.info) }
            attempt.phoneLock?.let { PhoneLockDetails(it, attempt) }
            if (attempt.photoId != null) {
                RowDivider()
                Detail(stringResource(R.string.detail_photo), stringResource(R.string.detail_photo_kept)) {
                    IconTile(R.drawable.ic_shield_check, size = 40.dp, tint = MaterialTheme.wcmpColors.good)
                }
            }
        }
        if (attempt.photoId != null) {
            LineButton(
                text = stringResource(R.string.photo_save),
                onClick = { askToSave = true },
                line = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenEdge)
                    .padding(top = 20.dp)
            )
        }
        LineButton(
            text = stringResource(R.string.delete),
            onClick = { askToDelete = true },
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenEdge)
                .padding(top = 12.dp, bottom = 20.dp)
        )
    }

    if (askToSave) {
        ConfirmDialog(
            title = stringResource(R.string.photo_save_title),
            body = stringResource(R.string.photo_save_body),
            confirm = stringResource(R.string.photo_save),
            confirmColor = MaterialTheme.colorScheme.primary,
            onConfirm = {
                askToSave = false
                onSaveCopy()
            },
            onDismiss = { askToSave = false }
        )
    }
    if (askToDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_one_title),
            body = stringResource(
                if (attempt.photoId != null) R.string.delete_one_with_photo else R.string.delete_one_body
            ),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                askToDelete = false
                onDelete()
            },
            onDismiss = { askToDelete = false }
        )
    }
}

@Composable
private fun PhoneLockDetails(tries: PhoneLockTries, attempt: Attempt) {
    RowDivider()
    val lastTry = clock(tries.lastTry)
    Detail(
        stringResource(R.string.phone_lock_tries),
        if (attempt.clock() == lastTry) tries.count.toString()
        else stringResource(R.string.phone_lock_tries_until, tries.count, lastTry)
    ) { IconTile(R.drawable.ic_smartphone, size = 40.dp, tint = MaterialTheme.wcmpColors.bad) }
    if (tries.unlockedAt == null) return
    RowDivider()
    val day = dayOf(tries.unlockedAt)
    Detail(
        stringResource(R.string.phone_lock_after),
        if (day == attempt.day()) clock(tries.unlockedAt)
        else stringResource(R.string.day_and_time, dayName(day), clock(tries.unlockedAt))
    ) { IconTile(R.drawable.ic_lock_open, size = 40.dp, tint = MaterialTheme.wcmpColors.warning) }
}

private fun PhotoProblem?.explanation(): Int = when (this) {
    PhotoProblem.PENDING -> R.string.no_photo_yet
    PhotoProblem.INTERRUPTED -> R.string.no_photo_interrupted
    PhotoProblem.SWITCHED_OFF -> R.string.no_photo_switched_off
    PhotoProblem.NOT_ALLOWED -> R.string.no_photo_not_allowed
    PhotoProblem.SCREEN_GONE -> R.string.no_photo_screen_gone
    PhotoProblem.NO_SCREEN -> R.string.no_photo_no_screen
    PhotoProblem.CAMERA_FAILED -> R.string.no_photo_camera_failed
    PhotoProblem.NOT_SAVED -> R.string.no_photo_not_saved
    null -> R.string.no_photo
}

@Composable
internal fun Detail(label: String, value: String, icon: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = CardEdge, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        icon()
        Column {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Photo(photoId: String, onOpen: () -> Unit, modifier: Modifier) {
    val photo by rememberPhoto(photoId, 1600)
    val ready = photo as? PhotoResult.Ready
    val ratio = ready?.image?.let { it.width.toFloat() / it.height } ?: 0.75f
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .aspectRatio(ratio, matchHeightConstraintsFirst = false)
            .clip(MaterialTheme.shapes.large)
            .background(
                if (ready != null) Color.Black else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(
                enabled = ready != null,
                onClickLabel = stringResource(R.string.photo_open),
                role = Role.Button,
                onClick = onOpen
            ),
        contentAlignment = Alignment.Center
    ) {
        when (val result = photo) {
            is PhotoResult.Ready -> FullPhoto(result.image, stringResource(R.string.photo_description))
            PhotoResult.Loading -> CircularProgressIndicator()
            PhotoResult.Unreadable, PhotoResult.KeyUnavailable -> Text(
                text = result.problem(),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp)
            )
        }
    }
}
