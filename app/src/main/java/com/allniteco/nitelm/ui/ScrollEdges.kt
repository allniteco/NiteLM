package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** RenderEffect blur needs API 31; low-RAM devices skip it and use an opaque scrim instead. */
@Composable
internal fun rememberBackdropBlur(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Build.VERSION.SDK_INT >= 31 &&
            context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == false
    }
}
