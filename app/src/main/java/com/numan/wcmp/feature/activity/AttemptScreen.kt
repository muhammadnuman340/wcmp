package com.numan.wcmp.feature.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.FullPhoto
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.PhotoResult
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.rememberPhoto

@Composable
fun AttemptScreen(
    attempt: Attempt,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onOpenPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    var askToDelete by rememberSaveable { mutableStateOf(false) }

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
        Text(
            text = stringResource(R.string.day_and_time, dayName(attempt.day()), attempt.clock()),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = ScreenEdge)
        )
        if (attempt.photoId != null) {
            Photo(attempt.photoId, onOpenPhoto, Modifier.padding(horizontal = ScreenEdge, vertical = 20.dp))
        } else if (attempt.isSuspicious) {
            Text(
                text = stringResource(R.string.attempt_no_photo),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = ScreenEdge, vertical = 20.dp)
            )
        }
        LineButton(
            text = stringResource(R.string.delete),
            onClick = { askToDelete = true },
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenEdge, vertical = 8.dp)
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
            PhotoResult.Unreadable -> Text(
                text = stringResource(R.string.photo_unreadable),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp)
            )
        }
    }
}
