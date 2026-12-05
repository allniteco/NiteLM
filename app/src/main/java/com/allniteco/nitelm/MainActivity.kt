package com.allniteco.nitelm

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.ui.NiteApp

class MainActivity : ComponentActivity() {
    private val vm: NiteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.decorView.isForceDarkAllowed = false
        var launchReleased by mutableStateOf(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && savedInstanceState == null) {
            launchReleased = false
            configureLaunchTransition { launchReleased = true }
        }
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            NiteApp(
                state, vm,
                legacyLaunch = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && savedInstanceState == null,
                launchReleased = launchReleased,
            )
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.onBackgrounded()
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun configureLaunchTransition(onRelease: () -> Unit) {
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!vm.state.value.ready) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        splashScreen.setOnExitAnimationListener { splash ->
            onRelease()
            if (vm.state.value.preferences.reducedMotion || !ValueAnimator.areAnimatorsEnabled()) {
                splash.remove()
            } else {
                val easing = PathInterpolator(.2f, .65f, .3f, 1f)
                splash.iconView?.animate()?.alpha(0f)
                    ?.setInterpolator(easing)?.setDuration(165)?.start()
                splash.animate().alpha(0f).setDuration(240)
                    .setInterpolator(easing)
                    .withEndAction { splash.remove() }
                    .start()
            }
        }
    }
}
