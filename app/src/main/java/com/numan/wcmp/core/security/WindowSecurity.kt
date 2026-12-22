package com.numan.wcmp.core.security

import android.app.Activity
import android.os.Build
import android.view.WindowManager

/** Keeps other apps from recording this window or drawing over its buttons. */
fun Activity.secureWindow() {
    window.setFlags(
        WindowManager.LayoutParams.FLAG_SECURE,
        WindowManager.LayoutParams.FLAG_SECURE
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        window.setHideOverlayWindows(true)
    }
    // Android 10 and 11 cannot hide overlays, so ignore touches that pass through one
    window.decorView.filterTouchesWhenObscured = true
}
