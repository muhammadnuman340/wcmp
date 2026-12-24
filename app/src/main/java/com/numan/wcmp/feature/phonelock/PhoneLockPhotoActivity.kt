package com.numan.wcmp.feature.phonelock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.numan.wcmp.R
import com.numan.wcmp.core.evidence.AndroidCameraCaptureStrategy
import com.numan.wcmp.core.evidence.CameraScreen
import com.numan.wcmp.core.security.secureWindow
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.ui.art.Backdrop
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.theme.WcmpTheme
import com.numan.wcmp.ui.theme.balanced
import com.numan.wcmp.ui.theme.wcmpColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Takes the photo of wrong tries at the phone's own lock. Android only gives the camera to an app that can
 * be seen, so this covers the lock for a moment, says what it is doing, and gives it back.
 */
class PhoneLockPhotoActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureWindow()
        CameraScreen.add(this)
        enableEdgeToEdge()
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID)
        // Android brought it back after stopping WCMP. That photo is over
        if (eventId == null || savedInstanceState != null) return finish()

        // Settings can't be read here, because this also opens before the first unlock after a restart
        setContent { WcmpTheme(true) { PhoneLockPhotoScreen() } }
        val photo = WcmpRepositoryProvider.phoneLockLogNow(this).takePhoto(eventId)
        lifecycleScope.launch {
            withTimeoutOrNull(AndroidCameraCaptureStrategy.LONGEST_WAIT_MILLIS) { photo.join() }
            finish()
        }
    }

    companion object {
        private const val EXTRA_EVENT_ID = "event_id"

        fun open(context: Context, eventId: String) = context.startActivity(
            Intent(context, PhoneLockPhotoActivity::class.java)
                .putExtra(EXTRA_EVENT_ID, eventId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }
}

@Composable
fun PhoneLockPhotoScreen(modifier: Modifier = Modifier) = Backdrop(modifier) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Shield(Modifier.width(150.dp))
        Text(
            stringResource(R.string.phone_lock_photo_title),
            style = MaterialTheme.typography.headlineMedium.balanced,
            color = MaterialTheme.wcmpColors.onPanel,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(R.string.phone_lock_photo_body),
            style = MaterialTheme.typography.bodyLarge.balanced,
            color = MaterialTheme.wcmpColors.onPanelQuiet,
            textAlign = TextAlign.Center
        )
    }
}
