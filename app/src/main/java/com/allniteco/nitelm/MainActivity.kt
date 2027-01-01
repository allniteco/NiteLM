package com.allniteco.nitelm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.animation.ValueAnimator
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.ThemeChoice
import com.allniteco.nitelm.ui.LaunchArrival
import com.allniteco.nitelm.ui.LaunchHandoff
import com.allniteco.nitelm.ui.LocalLaunchHandoff
import com.allniteco.nitelm.ui.NiteApp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset

class MainActivity : ComponentActivity() {
    private val vm: NiteViewModel by viewModels()
    private val handoff = LaunchHandoff()
    private var exitStarted = false

    private companion object { /** Milliseconds until the opening rests on Home's bot (tools/brand/gen_brand.py). */ const val INTRO = 480 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.decorView.isForceDarkAllowed = false
        var launchReleased by mutableStateOf(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && savedInstanceState == null) {
            handoff.awaiting = true
            handoff.settle = 0f
            launchReleased = false
            configureLaunchTransition { launchReleased = true }
        }
        if (savedInstanceState == null) {
            receive(intent)
            kotlin.concurrent.thread { Quick.publish(applicationContext) }
        }
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.ready, state.preferences.theme) { if (state.ready) applyNightMode(state.preferences.theme) }
            CompositionLocalProvider(LocalLaunchHandoff provides handoff) {
                NiteApp(
                    state, vm,
                    legacyLaunch = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && savedInstanceState == null,
                    launchReleased = launchReleased,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Text or a file shared from another app, or what a shortcut or the widget opens. */
    private fun receive(intent: Intent?) {
        // Opened again from recents, the old share is not repeated.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val file = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                if (file != null || text != null) vm.receive(text, file)
            }
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { vm.receive(it, null) }
            else -> Quick.of(intent.action)?.let { vm.quick.value = it }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onForegrounded()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.onBackgrounded()
    }

    // Android draws the opening screen before the app runs; the per-app night mode is how it learns the app's theme.
    private fun applyNightMode(theme: ThemeChoice) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(android.app.UiModeManager::class.java).setApplicationNightMode(when (theme) {
            ThemeChoice.System -> android.app.UiModeManager.MODE_NIGHT_AUTO
            ThemeChoice.Light -> android.app.UiModeManager.MODE_NIGHT_NO
            ThemeChoice.Dark -> android.app.UiModeManager.MODE_NIGHT_YES
        })
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun configureLaunchTransition(onRelease: () -> Unit) {
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!vm.state.value.ready) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                // Some launches (adb, a few launchers) skip the splash, so its exit callback never runs to show Home.
                content.postDelayed({
                    onRelease()
                    if (!exitStarted) { handoff.awaiting = false; handoff.settle = 1f }
                }, 2_000)
                return true
            }
        })
        splashScreen.setOnExitAnimationListener { splash ->
            exitStarted = true
            onRelease()
            val icon = splash.iconView
            if (vm.state.value.preferences.reducedMotion || !ValueAnimator.areAnimatorsEnabled() || icon == null) {
                handoff.awaiting = false
                handoff.settle = 1f
                splash.remove()
                return@setOnExitAnimationListener
            }
            // Lets the intro finish before handing over, even when the app is ready sooner. Its length is INTRO, not Android's
            // iconAnimationDuration: that also counts the blinks it goes on with while a slow start keeps it waiting.
            val introLeft = (splash.iconAnimationStart?.toEpochMilli() ?: 0L) +
                (INTRO * (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ValueAnimator.getDurationScale()
                else android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f))).toLong() -
                System.currentTimeMillis()
            var gone = false
            fun fade() {
                if (gone) return
                gone = true
                handoff.awaiting = false
                handoff.arrival = null
                handoff.settle = 1f
                val easing = PathInterpolator(.2f, .65f, .3f, 1f)
                icon.animate().alpha(0f).setInterpolator(easing).setDuration(165).start()
                splash.animate().alpha(0f).setDuration(240).setInterpolator(easing).withEndAction { splash.remove() }.start()
            }
            icon.postDelayed({
                // The opening bot sits centred in the icon and is as large as Home's (tools/brand/gen_brand.py):
                // Home's bot takes over from exactly there.
                val at = IntArray(2).also(icon::getLocationInWindow)
                handoff.arrival = LaunchArrival(
                    Offset(at[0] + icon.width / 2f, at[1] + icon.height / 2f),
                ) {
                    if (!gone) { gone = true; splash.remove() }
                }
                // Home is not on screen (a conversation was open): fade out as before.
                icon.postDelayed(::fade, 400)
            }, introLeft.coerceIn(0L, 3000L))
        }
    }
}
